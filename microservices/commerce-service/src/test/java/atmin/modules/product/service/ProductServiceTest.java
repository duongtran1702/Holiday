package atmin.modules.product.service;

import atmin.commerce.infrastructure.OutboxService;
import atmin.common.event.CommerceEvents.ProductPriceDroppedEvent;
import atmin.common.event.CommerceEvents.VariantRestockedEvent;
import atmin.modules.product.api.ProductInternalApiImpl;
import atmin.modules.product.catalog.repository.ProductCatalogRepository;
import atmin.modules.product.dto.CreateProductDto;
import atmin.modules.product.dto.CursorPageResponse;
import atmin.modules.product.dto.ProductDto;
import atmin.modules.product.entity.CatalogProductImage;
import atmin.modules.product.entity.CatalogVariant;
import atmin.modules.product.entity.Product;
import atmin.modules.product.mapper.ProductMapper;
import atmin.modules.product.repository.CatalogProductImageRepository;
import atmin.modules.product.repository.CatalogSizeChartRepository;
import atmin.modules.product.repository.CatalogStockMovementRepository;
import atmin.modules.product.repository.CatalogVariantRepository;
import atmin.modules.product.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void cursorPaginationCapsLimitAt48AndFallsBackToMysqlWhenMongoFails() {
        ProductRepository productRepo = mock(ProductRepository.class);
        ProductCatalogRepository catalogRepo = mock(ProductCatalogRepository.class);
        CatalogSizeChartRepository sizeChartRepo = mock(CatalogSizeChartRepository.class);
        MongoTemplate mongoTemplate = mock(MongoTemplate.class);
        TransactionTemplate txTemplate = mock(TransactionTemplate.class);
        when(txTemplate.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(mock(TransactionStatus.class));
        });

        OutboxService outboxService = mock(OutboxService.class);
        ProductInternalApiImpl internalApi = new ProductInternalApiImpl(
                productRepo, mock(CatalogVariantRepository.class),
                mock(CatalogStockMovementRepository.class), new ProductMapper(),
                mock(ApplicationEventPublisher.class), outboxService);

        ProductService service = new ProductService(
                productRepo, catalogRepo, sizeChartRepo, mock(CatalogProductImageRepository.class), new ProductMapper(),
                mongoTemplate, mock(ApplicationEventPublisher.class), txTemplate, internalApi, outboxService);

        when(mongoTemplate.find(any(Query.class), eq(atmin.modules.product.catalog.document.ProductCatalogDocument.class)))
                .thenThrow(new RuntimeException("Mongo connection refused"));

        Product p1 = Product.builder().id("id-1").name("A").price(BigDecimal.TEN).status("ACTIVE").build();
        Product p2 = Product.builder().id("id-2").name("B").price(BigDecimal.TEN).status("ACTIVE").build();
        when(productRepo.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(p1, p2));

        CursorPageResponse<ProductDto> page1 = service.getProductsCursor(null, null, null, null, 200);
        assertEquals(48, page1.getLimit());
        assertEquals(2, page1.getItems().size());
        assertFalse(page1.isHasNext());

        CursorPageResponse<ProductDto> pageSized1 = service.getProductsCursor(null, null, null, null, 1);
        assertTrue(pageSized1.isHasNext());
        assertNotNull(pageSized1.getNextCursor());

        CursorPageResponse<ProductDto> page2 = service.getProductsCursor(null, null, null, pageSized1.getNextCursor(), 1);
        assertEquals(1, page2.getItems().size());
        assertEquals("id-2", page2.getItems().getFirst().getId());
        assertFalse(page2.isHasNext());
    }

    @Test
    void salePricePreservesOriginalPriceCalculatesDiscountAndRejectsInvalidValues() {
        ProductMapper mapper = new ProductMapper();
        Product product = new Product();

        // Sale lần 1: giá gốc 200k, sale 150k -> giảm 25%
        CreateProductDto sale1 = CreateProductDto.builder()
                .name("Áo Polo")
                .price(BigDecimal.valueOf(200_000))
                .salePrice(BigDecimal.valueOf(150_000))
                .build();
        mapper.applyCreateDto(sale1, product);
        ProductDto dto1 = mapper.toDto(product);
        assertEquals(BigDecimal.valueOf(200_000), dto1.getPrice());
        assertEquals(BigDecimal.valueOf(150_000), dto1.getSalePrice());
        assertEquals(25, dto1.getDiscountPercent());
        assertEquals(BigDecimal.valueOf(150_000), product.resolveEffectivePrice());

        // Sale lần 2: đổi giá sale thành 120k, giá gốc vẫn 200k -> giảm 40%
        CreateProductDto sale2 = CreateProductDto.builder()
                .name("Áo Polo")
                .price(BigDecimal.valueOf(200_000))
                .salePrice(BigDecimal.valueOf(120_000))
                .build();
        mapper.applyCreateDto(sale2, product);
        ProductDto dto2 = mapper.toDto(product);
        assertEquals(BigDecimal.valueOf(200_000), dto2.getPrice());
        assertEquals(BigDecimal.valueOf(120_000), dto2.getSalePrice());
        assertEquals(40, dto2.getDiscountPercent());

        // Hủy sale: salePrice = null -> về giá gốc 200k, discountPercent = 0
        CreateProductDto clearSale = CreateProductDto.builder()
                .name("Áo Polo")
                .price(BigDecimal.valueOf(200_000))
                .salePrice(null)
                .build();
        mapper.applyCreateDto(clearSale, product);
        ProductDto dtoCleared = mapper.toDto(product);
        assertNull(dtoCleared.getSalePrice());
        assertEquals(0, dtoCleared.getDiscountPercent());
        assertEquals(BigDecimal.valueOf(200_000), product.resolveEffectivePrice());

        // Biên lỗi: salePrice <= 0 hoặc >= price
        assertThrows(IllegalArgumentException.class, () -> mapper.applyCreateDto(
                CreateProductDto.builder().name("X").price(BigDecimal.valueOf(200_000)).salePrice(BigDecimal.ZERO).build(),
                new Product()));
        assertThrows(IllegalArgumentException.class, () -> mapper.applyCreateDto(
                CreateProductDto.builder().name("X").price(BigDecimal.valueOf(200_000)).salePrice(BigDecimal.valueOf(200_000)).build(),
                new Product()));
        assertThrows(IllegalArgumentException.class, () -> mapper.applyCreateDto(
                CreateProductDto.builder().name("X").price(BigDecimal.valueOf(200_000)).salePrice(BigDecimal.valueOf(250_000)).build(),
                new Product()));
    }

    @Test
    void updateProductEmitsPriceDroppedAndVariantRestockedOutboxEvents() {
        ProductRepository productRepo = mock(ProductRepository.class);
        CatalogSizeChartRepository sizeChartRepo = mock(CatalogSizeChartRepository.class);
        OutboxService outboxService = mock(OutboxService.class);
        ProductMapper mapper = new ProductMapper();
        ProductInternalApiImpl internalApi = new ProductInternalApiImpl(
                productRepo, mock(CatalogVariantRepository.class),
                mock(CatalogStockMovementRepository.class), mapper,
                mock(ApplicationEventPublisher.class), outboxService);

        ProductService service = new ProductService(
                productRepo, mock(ProductCatalogRepository.class), sizeChartRepo, mock(CatalogProductImageRepository.class), mapper,
                mock(MongoTemplate.class), mock(ApplicationEventPublisher.class),
                mock(TransactionTemplate.class), internalApi, outboxService);

        Product existing = Product.builder()
                .id("prod-1").name("Áo Polo").price(BigDecimal.valueOf(200_000)).status("ACTIVE")
                .variants(new LinkedHashSet<>()).build();
        existing.getVariants().add(CatalogVariant.builder()
                .id("v-m").product(existing).sku("P-M-DEN").size("M").color("Đen").quantity(0).build());
        existing.getVariants().add(CatalogVariant.builder()
                .id("v-l").product(existing).sku("P-L-DEN").size("L").color("Đen").quantity(2).build());

        when(productRepo.findById("prod-1")).thenReturn(Optional.of(existing));
        when(productRepo.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));
        when(sizeChartRepo.findByProductIdOrderBySizeAsc("prod-1")).thenReturn(List.of());

        CreateProductDto updateDto = CreateProductDto.builder()
                .name("Áo Polo")
                .price(BigDecimal.valueOf(200_000))
                .salePrice(BigDecimal.valueOf(150_000))
                .stock(Map.of("M-Đen", 5, "L-Đen", 6))
                .build();

        service.updateProduct("prod-1", updateDto);

        verify(outboxService).recordCommerceEvent(
                eq("PRODUCT"), eq("prod-1"), eq("PRODUCT_PRICE_DROPPED"),
                argThat((ProductPriceDroppedEvent e) ->
                        "prod-1".equals(e.productId())
                                && BigDecimal.valueOf(200_000).compareTo(e.oldEffectivePrice()) == 0
                                && BigDecimal.valueOf(150_000).compareTo(e.newEffectivePrice()) == 0
                                && e.discountPercent() == 25));

        verify(outboxService).recordCommerceEvent(
                eq("VARIANT"), eq("v-m"), eq("VARIANT_RESTOCKED"),
                argThat((VariantRestockedEvent e) ->
                        "M".equals(e.size()) && "Đen".equals(e.color())
                                && e.previousQuantity() == 0 && e.newQuantity() == 5));

        verify(outboxService, never()).recordCommerceEvent(
                eq("VARIANT"), eq("v-l"), eq("VARIANT_RESTOCKED"), any());
    }

    @Test
    void createProductPersistsMultipleImagesAndSetsCoverImage() {
        ProductRepository productRepo = mock(ProductRepository.class);
        CatalogProductImageRepository imageRepo = mock(CatalogProductImageRepository.class);
        CatalogSizeChartRepository sizeChartRepo = mock(CatalogSizeChartRepository.class);
        ProductMapper mapper = new ProductMapper();
        OutboxService outboxService = mock(OutboxService.class);
        ProductInternalApiImpl internalApi = new ProductInternalApiImpl(
                productRepo, mock(CatalogVariantRepository.class),
                mock(CatalogStockMovementRepository.class), mapper,
                mock(ApplicationEventPublisher.class), outboxService);

        ProductService service = new ProductService(
                productRepo, mock(ProductCatalogRepository.class), sizeChartRepo, imageRepo, mapper,
                mock(MongoTemplate.class), mock(ApplicationEventPublisher.class),
                mock(TransactionTemplate.class), internalApi, outboxService);

        when(productRepo.save(any(Product.class))).thenAnswer(inv -> {
            Product p = inv.getArgument(0);
            p.setId("prod-multi");
            return p;
        });
        when(sizeChartRepo.findByProductIdOrderBySizeAsc("prod-multi")).thenReturn(List.of());

        CreateProductDto dto = CreateProductDto.builder()
                .name("Áo Đa Ảnh")
                .price(BigDecimal.valueOf(300_000))
                .images(List.of("https://img.test/a.jpg", "https://img.test/b.jpg", "https://img.test/a.jpg"))
                .build();

        ProductDto result = service.createProduct(dto);

        assertEquals("https://img.test/a.jpg", result.getImage());
        assertEquals(List.of("https://img.test/a.jpg", "https://img.test/b.jpg"), result.getImages());
        verify(imageRepo).saveAll(argThat((Iterable<CatalogProductImage> saved) -> {
            int count = 0;
            for (CatalogProductImage ignored : saved) count++;
            return count == 2;
        }));
    }

    @Test
    void sizeOnlyVariantsStoreStockBySizeWithoutColor() {
        ProductMapper mapper = new ProductMapper();
        Product product = new Product();
        CreateProductDto dto = CreateProductDto.builder()
                .name("Áo Thun Mẫu Đơn")
                .price(BigDecimal.valueOf(250_000))
                .sizes(new LinkedHashSet<>(List.of("S", "M", "L", "XL")))
                .stock(Map.of("S", 10, "M", 20, "L", 15, "XL", 5))
                .build();

        mapper.applyCreateDto(dto, product);
        ProductDto mapped = mapper.toDto(product);

        assertTrue(mapped.getColors().isEmpty());
        assertEquals(new LinkedHashSet<>(List.of("S", "M", "L", "XL")), mapped.getSizes());
        assertEquals(20, mapped.getStock().get("M"));
        assertEquals(5, mapped.getStock().get("XL"));
        assertEquals("M", Product.buildVariantKey("M", ""));
        assertEquals("M", Product.buildVariantKey("M", null));
    }

    @Test
    void multiCategoryAndMultiBadgeNormalizeAndClearMaterial() {
        ProductMapper mapper = new ProductMapper();
        Product product = new Product();
        CreateProductDto dto = CreateProductDto.builder()
                .name("Áo Khoác Bomber")
                .categories(List.of("Áo", " Áo Khoác ", "Áo"))
                .badges(List.of("Bán chạy", " Mới ", "Bán chạy"))
                .material("Cotton 100%")
                .price(BigDecimal.valueOf(500_000))
                .build();

        mapper.applyCreateDto(dto, product);
        ProductDto mapped = mapper.toDto(product);

        assertEquals("Áo, Áo Khoác", mapped.getCategory());
        assertEquals(List.of("Áo", "Áo Khoác"), mapped.getCategories());
        assertEquals("Bán chạy, Mới", mapped.getBadge());
        assertEquals(List.of("Bán chạy", "Mới"), mapped.getBadges());
        assertNull(product.getMaterial());
        assertNull(mapped.getMaterial());
    }
}

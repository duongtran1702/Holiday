package atmin.modules.product.service;

import atmin.commerce.infrastructure.OutboxService;
import atmin.common.event.CommerceEvents.ProductPriceDroppedEvent;
import atmin.common.exception.ResourceNotFoundException;
import atmin.modules.product.api.ProductInternalApiImpl;
import atmin.modules.product.catalog.document.ProductCatalogDocument;
import atmin.modules.product.catalog.repository.ProductCatalogRepository;
import atmin.modules.product.catalog.sync.ProductCatalogChangedEvent;
import atmin.modules.product.dto.CreateProductDto;
import atmin.modules.product.dto.CursorPageResponse;
import atmin.modules.product.dto.ProductDto;
import atmin.modules.product.dto.SizeChartDto;
import atmin.modules.product.entity.CatalogProductImage;
import atmin.modules.product.entity.CatalogSizeChart;
import atmin.modules.product.entity.CatalogVariant;
import atmin.modules.product.entity.Product;
import atmin.modules.product.mapper.ProductMapper;
import atmin.modules.product.repository.CatalogProductImageRepository;
import atmin.modules.product.repository.CatalogSizeChartRepository;
import atmin.modules.product.repository.ProductRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProductService {

    private static final int MAX_PAGE_SIZE = 48;

    private final ProductRepository productRepository;
    private final ProductCatalogRepository productCatalogRepository;
    private final CatalogSizeChartRepository sizeChartRepository;
    private final CatalogProductImageRepository productImageRepository;
    private final ProductMapper productMapper;
    private final MongoTemplate mongoTemplate;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final ProductInternalApiImpl productInternalApi;
    private final OutboxService outboxService;

    @Transactional(readOnly = true)
    public List<ProductDto> getAllProducts() {
        // Admin management always reads directly from the MySQL write model so newly created/updated/deleted products appear immediately.
        Sort adminOrder = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("name"));
        return mapProductsWithImages(productRepository.findAll(adminOrder));
    }

    public Page<ProductDto> getProducts(String search, String category, String sort, Pageable pageable) {
        int safeSize = Math.min(Math.max(pageable.getPageSize(), 1), MAX_PAGE_SIZE);
        int safePage = Math.max(pageable.getPageNumber(), 0);
        Sort resolvedSort = resolveSort(sort);
        Pageable cappedPageable = PageRequest.of(safePage, safeSize, resolvedSort);

        try {
            Criteria criteria = buildActiveMongoCriteria(search, category);
            Query query = Query.query(criteria).with(cappedPageable);
            List<ProductDto> items = mongoTemplate.find(query, ProductCatalogDocument.class).stream()
                    .map(productMapper::toDto)
                    .toList();
            return PageableExecutionUtils.getPage(
                    items,
                    cappedPageable,
                    () -> mongoTemplate.count(Query.query(criteria), ProductCatalogDocument.class));
        } catch (Exception ex) {
            log.warn("[Catalog] MongoDB unavailable, fallback MySQL for getProducts: {}", ex.getMessage());
            return findProductsFromMysql(search, category, cappedPageable);
        }
    }

    public CursorPageResponse<ProductDto> getProductsCursor(String search, String category, String sort,
                                                            String cursor, int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), MAX_PAGE_SIZE);
        List<ProductDto> fullSorted;
        try {
            Criteria criteria = buildActiveMongoCriteria(search, category);
            Query query = Query.query(criteria).with(resolveSort(sort));
            fullSorted = mongoTemplate.find(query, ProductCatalogDocument.class).stream()
                    .map(productMapper::toDto)
                    .toList();
        } catch (Exception ex) {
            log.warn("[Catalog] MongoDB unavailable, fallback MySQL for cursor pagination: {}", ex.getMessage());
            fullSorted = findAllActiveFromMysql(search, category, resolveSort(sort));
        }

        int startIdx = 0;
        if (cursor != null && !cursor.isBlank()) {
            String lastId = decodeCursor(cursor);
            for (int i = 0; i < fullSorted.size(); i++) {
                if (Objects.equals(fullSorted.get(i).getId(), lastId)) {
                    startIdx = i + 1;
                    break;
                }
            }
        }

        int endIdx = Math.min(startIdx + safeLimit, fullSorted.size());
        List<ProductDto> slice = startIdx < fullSorted.size()
                ? fullSorted.subList(startIdx, endIdx)
                : List.of();
        boolean hasNext = endIdx < fullSorted.size();
        String nextCursor = hasNext && !slice.isEmpty() ? encodeCursor(slice.getLast().getId()) : null;

        return CursorPageResponse.<ProductDto>builder()
                .items(slice)
                .nextCursor(nextCursor)
                .hasNext(hasNext)
                .limit(safeLimit)
                .build();
    }

    @Cacheable(value = "cache:catalog:detail", key = "#id")
    public ProductDto getProductById(String id) {
        try {
            return productCatalogRepository.findById(id)
                    .map(productMapper::toDto)
                    .orElseGet(() -> findProductFromMysqlOrThrow(id));
        } catch (Exception ex) {
            log.warn("[Catalog] MongoDB unavailable for getProductById {}, fallback MySQL: {}", id, ex.getMessage());
            return findProductFromMysqlOrThrow(id);
        }
    }

    @Transactional
    public ProductDto createProduct(CreateProductDto dto) {
        Product product = new Product();
        productMapper.applyCreateDto(dto, product);
        Product savedProduct = productRepository.save(product);
        List<String> savedImages = replaceImagesInternal(savedProduct.getId(), dto.getImage(), dto.getImages());
        if (dto.getSizeCharts() != null) {
            replaceSizeChartsInternal(savedProduct.getId(), dto.getSizeCharts());
        }
        eventPublisher.publishEvent(ProductCatalogChangedEvent.upserted(savedProduct.getId()));
        ProductDto res = productMapper.toDto(savedProduct, savedImages);
        res.setSizeCharts(getSizeCharts(savedProduct.getId()));
        return res;
    }

    @Transactional
    public ProductDto updateProduct(String id, CreateProductDto dto) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", id));
        BigDecimal oldEffectivePrice = product.resolveEffectivePrice();
        Map<String, Integer> oldStockMap = product.extractStockMap();

        productMapper.applyCreateDto(dto, product);
        Product updatedProduct = productRepository.save(product);
        List<String> savedImages = replaceImagesInternal(id, dto.getImage(), dto.getImages());
        if (dto.getSizeCharts() != null) {
            replaceSizeChartsInternal(id, dto.getSizeCharts());
        }

        BigDecimal newEffectivePrice = updatedProduct.resolveEffectivePrice();
        if (oldEffectivePrice != null && oldEffectivePrice.compareTo(BigDecimal.ZERO) > 0
                && newEffectivePrice != null && newEffectivePrice.compareTo(BigDecimal.ZERO) > 0
                && newEffectivePrice.compareTo(oldEffectivePrice) < 0) {
            int pct = oldEffectivePrice.subtract(newEffectivePrice)
                    .multiply(BigDecimal.valueOf(100))
                    .divide(oldEffectivePrice, 0, RoundingMode.HALF_UP)
                    .intValue();
            outboxService.recordCommerceEvent(
                    "PRODUCT",
                    updatedProduct.getId(),
                    "PRODUCT_PRICE_DROPPED",
                    new ProductPriceDroppedEvent(
                            updatedProduct.getId(),
                            updatedProduct.getName(),
                            oldEffectivePrice,
                            newEffectivePrice,
                            Math.max(pct, 1)
                    ));
        }

        if (updatedProduct.getVariants() != null) {
            for (CatalogVariant variant : updatedProduct.getVariants()) {
                String key = Product.buildVariantKey(variant.getSize(), variant.getColor());
                int prevQty = oldStockMap.getOrDefault(key, 0);
                int newQty = variant.getQuantity() != null ? variant.getQuantity() : 0;
                productInternalApi.recordRestockIfBackInStock(variant, prevQty, newQty);
            }
        }

        eventPublisher.publishEvent(ProductCatalogChangedEvent.upserted(updatedProduct.getId()));
        ProductDto res = productMapper.toDto(updatedProduct, savedImages);
        res.setSizeCharts(getSizeCharts(id));
        return res;
    }

    @Transactional
    public void deleteProduct(String id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", id));
        productRepository.delete(product);
        eventPublisher.publishEvent(ProductCatalogChangedEvent.deleted(id));
    }

    @Transactional(readOnly = true)
    public List<SizeChartDto> getSizeCharts(String productId) {
        return sizeChartRepository.findByProductIdOrderBySizeAsc(productId).stream()
                .map(productMapper::toSizeChartDto)
                .toList();
    }

    @Transactional
    public List<SizeChartDto> upsertSizeCharts(String productId, List<SizeChartDto> rows) {
        productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", productId));
        replaceSizeChartsInternal(productId, rows);
        return getSizeCharts(productId);
    }

    private void replaceSizeChartsInternal(String productId, List<SizeChartDto> rows) {
        sizeChartRepository.deleteByProductId(productId);
        sizeChartRepository.flush();
        if (rows == null || rows.isEmpty()) {
            return;
        }
        List<CatalogSizeChart> entities = rows.stream()
                .map(r -> CatalogSizeChart.builder()
                        .productId(productId)
                        .size(r.getSize())
                        .chestMin(r.getChestMin())
                        .chestMax(r.getChestMax())
                        .waistMin(r.getWaistMin())
                        .waistMax(r.getWaistMax())
                        .hipMin(r.getHipMin())
                        .hipMax(r.getHipMax())
                        .heightMin(r.getHeightMin())
                        .heightMax(r.getHeightMax())
                        .weightMin(r.getWeightMin())
                        .weightMax(r.getWeightMax())
                        .build())
                .toList();
        sizeChartRepository.saveAll(entities);
    }

    private ProductDto findProductFromMysqlOrThrow(String id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", id));
        List<String> images = productImageRepository.findByProductIdOrderBySortOrderAsc(id).stream()
                .map(CatalogProductImage::getUrl)
                .toList();
        ProductDto dto = productMapper.toDto(product, images);
        dto.setSizeCharts(getSizeCharts(id));
        return dto;
    }

    private List<String> replaceImagesInternal(String productId, String primaryImage, List<String> extraImages) {
        productImageRepository.deleteByProductId(productId);
        productImageRepository.flush();
        List<String> normalized = ProductMapper.normalizeImages(primaryImage, extraImages);
        if (normalized.isEmpty()) {
            return List.of();
        }
        List<CatalogProductImage> entities = new ArrayList<>();
        for (int i = 0; i < normalized.size(); i++) {
            entities.add(CatalogProductImage.builder()
                    .productId(productId)
                    .url(normalized.get(i))
                    .sortOrder(i)
                    .build());
        }
        productImageRepository.saveAll(entities);
        return normalized;
    }

    private List<ProductDto> mapProductsWithImages(List<Product> products) {
        if (products == null || products.isEmpty()) {
            return List.of();
        }
        List<String> ids = products.stream().map(Product::getId).toList();
        Map<String, List<String>> imagesByProduct = new java.util.HashMap<>();
        for (CatalogProductImage img : productImageRepository.findByProductIdInOrderBySortOrderAsc(ids)) {
            imagesByProduct.computeIfAbsent(img.getProductId(), k -> new ArrayList<>()).add(img.getUrl());
        }
        return products.stream()
                .map(p -> productMapper.toDto(p, imagesByProduct.get(p.getId())))
                .toList();
    }

    private Criteria buildActiveMongoCriteria(String search, String category) {
        LocalDateTime now = LocalDateTime.now();
        List<Criteria> criteriaList = new ArrayList<>();
        criteriaList.add(Criteria.where("status").is("ACTIVE"));
        criteriaList.add(new Criteria().orOperator(
                Criteria.where("availableFrom").is(null),
                Criteria.where("availableFrom").lte(now)
        ));
        if (search != null && !search.trim().isEmpty()) {
            criteriaList.add(Criteria.where("name").regex(Pattern.quote(search.trim()), "i"));
        }
        if (category != null && !category.trim().isEmpty() && !"Tất cả".equalsIgnoreCase(category.trim())) {
            String trimmedCat = category.trim();
            criteriaList.add(new Criteria().orOperator(
                    Criteria.where("categories").is(trimmedCat),
                    Criteria.where("category").regex("(^|,\\s*)" + Pattern.quote(trimmedCat) + "(\\s*,|$)", "i")
            ));
        }
        return new Criteria().andOperator(criteriaList);
    }

    private Page<ProductDto> findProductsFromMysql(String search, String category, Pageable pageable) {
        return transactionTemplate.execute(status -> {
            status.setRollbackOnly();
            Specification<Product> spec = buildMysqlSpec(search, category);
            Page<Product> page = productRepository.findAll(spec, pageable);
            List<ProductDto> content = mapProductsWithImages(page.getContent());
            return new PageImpl<>(content, pageable, page.getTotalElements());
        });
    }

    private List<ProductDto> findAllActiveFromMysql(String search, String category, Sort sort) {
        return transactionTemplate.execute(status -> {
            status.setRollbackOnly();
            return mapProductsWithImages(productRepository.findAll(buildMysqlSpec(search, category), sort));
        });
    }

    private Specification<Product> buildMysqlSpec(String search, String category) {
        LocalDateTime now = LocalDateTime.now();
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("status"), "ACTIVE"));
            predicates.add(cb.or(
                    cb.isNull(root.get("availableFrom")),
                    cb.lessThanOrEqualTo(root.get("availableFrom"), now)
            ));
            if (search != null && !search.trim().isEmpty()) {
                predicates.add(cb.like(cb.lower(root.get("name")), "%" + search.trim().toLowerCase() + "%"));
            }
            if (category != null && !category.trim().isEmpty() && !"Tất cả".equalsIgnoreCase(category.trim())) {
                String trimmedCat = category.trim();
                predicates.add(cb.or(
                        cb.equal(root.get("category"), trimmedCat),
                        cb.like(cb.concat(cb.literal(", "), cb.concat(cb.coalesce(root.get("category"), ""), cb.literal(","))),
                                "%, " + trimmedCat + ",%"),
                        cb.like(cb.concat(cb.literal(","), cb.concat(cb.coalesce(root.get("category"), ""), cb.literal(","))),
                                "%," + trimmedCat + ",%")
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private Sort resolveSort(String sort) {
        if (sort == null || sort.trim().isEmpty()) {
            return Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));
        }
        return switch (sort) {
            case "Giá tăng" -> Sort.by(Sort.Order.asc("price"), Sort.Order.asc("id"));
            case "Giá giảm" -> Sort.by(Sort.Order.desc("price"), Sort.Order.asc("id"));
            case "Đánh giá" -> Sort.by(Sort.Order.desc("rating"), Sort.Order.asc("id"));
            default -> Sort.by(Sort.Order.desc("createdAt"), Sort.Order.asc("id"));
        };
    }

    private String encodeCursor(String id) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(id.getBytes(StandardCharsets.UTF_8));
    }

    private String decodeCursor(String cursor) {
        try {
            return new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            return cursor;
        }
    }
}

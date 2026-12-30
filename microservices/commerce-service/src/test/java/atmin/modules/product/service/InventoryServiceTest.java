package atmin.modules.product.service;

import atmin.commerce.infrastructure.OutboxService;
import atmin.common.event.CommerceEvents.VariantRestockedEvent;
import atmin.modules.product.api.ProductInternalApiImpl;
import atmin.modules.product.dto.StockAdjustmentRequest;
import atmin.modules.product.entity.CatalogStockMovement;
import atmin.modules.product.entity.CatalogVariant;
import atmin.modules.product.entity.Product;
import atmin.modules.product.mapper.ProductMapper;
import atmin.modules.product.repository.CatalogStockMovementRepository;
import atmin.modules.product.repository.CatalogVariantRepository;
import atmin.modules.product.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InventoryServiceTest {

    @Test
    void adjustVariantStockEmitsRestockedOnlyWhenTransitioningFromZeroToPositive() {
        CatalogVariantRepository variantRepo = mock(CatalogVariantRepository.class);
        CatalogStockMovementRepository movementRepo = mock(CatalogStockMovementRepository.class);
        OutboxService outboxService = mock(OutboxService.class);
        ProductInternalApiImpl productInternalApi = new ProductInternalApiImpl(
                mock(ProductRepository.class), variantRepo,
                movementRepo, new ProductMapper(), mock(ApplicationEventPublisher.class), outboxService);

        InventoryService inventoryService = new InventoryService(
                variantRepo, movementRepo, productInternalApi, mock(ApplicationEventPublisher.class), outboxService);

        Product product = Product.builder().id("prod-1").name("Áo Sơ Mi Linen").price(BigDecimal.valueOf(350_000)).build();
        CatalogVariant outOfStock = CatalogVariant.builder()
                .id("var-1").product(product).sku("SM-M-TRANG").size("M").color("Trắng").quantity(0).lowStockThreshold(5).build();
        CatalogVariant alreadyInStock = CatalogVariant.builder()
                .id("var-2").product(product).sku("SM-L-TRANG").size("L").color("Trắng").quantity(2).lowStockThreshold(5).build();

        when(variantRepo.findByIdForUpdate("var-1")).thenReturn(Optional.of(outOfStock));
        when(variantRepo.findByIdForUpdate("var-2")).thenReturn(Optional.of(alreadyInStock));
        when(variantRepo.save(any(CatalogVariant.class))).thenAnswer(inv -> inv.getArgument(0));

        StockAdjustmentRequest restockReq = new StockAdjustmentRequest();
        restockReq.setQuantity(4);
        restockReq.setReason("MANUAL_RESTOCK");
        inventoryService.adjustVariantStock("var-1", restockReq, "admin-1");

        verify(outboxService, times(1)).recordCommerceEvent(
                eq("VARIANT"), eq("var-1"), eq("VARIANT_RESTOCKED"),
                argThat((VariantRestockedEvent e) ->
                        "prod-1".equals(e.productId())
                                && "M".equals(e.size())
                                && "Trắng".equals(e.color())
                                && e.previousQuantity() == 0
                                && e.newQuantity() == 4));

        StockAdjustmentRequest topUpReq = new StockAdjustmentRequest();
        topUpReq.setDelta(3);
        inventoryService.adjustVariantStock("var-2", topUpReq, "admin-1");

        verify(outboxService, never()).recordCommerceEvent(
                eq("VARIANT"), eq("var-2"), eq("VARIANT_RESTOCKED"), any());
    }

    @Test
    void releaseStockForOrderEmitsRestockedWhenTransitioningFromZeroToPositive() {
        CatalogVariantRepository variantRepo = mock(CatalogVariantRepository.class);
        CatalogStockMovementRepository movementRepo = mock(CatalogStockMovementRepository.class);
        OutboxService outboxService = mock(OutboxService.class);
        ProductInternalApiImpl productInternalApi = new ProductInternalApiImpl(
                mock(ProductRepository.class), variantRepo,
                movementRepo, new ProductMapper(), mock(ApplicationEventPublisher.class), outboxService);

        Product product = Product.builder().id("prod-1").name("Váy Midi").price(BigDecimal.valueOf(500_000)).build();
        CatalogVariant variant = CatalogVariant.builder()
                .id("var-9").product(product).sku("VM-S-DEN").size("S").color("Đen").quantity(0).build();

        when(variantRepo.findVariantForUpdate("prod-1", "S", "Đen")).thenReturn(Optional.of(variant));
        when(movementRepo.existsByReasonAndRefTypeAndRefIdAndVariantId(anyString(), anyString(), anyString(), eq("var-9")))
                .thenReturn(false);
        when(variantRepo.save(any(CatalogVariant.class))).thenAnswer(inv -> inv.getArgument(0));
        when(movementRepo.save(any(CatalogStockMovement.class))).thenAnswer(inv -> inv.getArgument(0));

        productInternalApi.releaseStockForOrder("prod-1", "S-Đen", 2, "ORDER_CANCEL", "ORDER", "ord-1", "user-1");

        verify(outboxService).recordCommerceEvent(
                eq("VARIANT"), eq("var-9"), eq("VARIANT_RESTOCKED"),
                argThat((VariantRestockedEvent e) ->
                        "prod-1".equals(e.productId()) && e.previousQuantity() == 0 && e.newQuantity() == 2));
    }
}

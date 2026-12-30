package atmin.modules.product.service;

import atmin.commerce.infrastructure.OutboxService;
import atmin.common.exception.ResourceNotFoundException;
import atmin.modules.product.api.LowStockVariantDto;
import atmin.modules.product.api.ProductInternalApiImpl;
import atmin.modules.product.catalog.sync.ProductCatalogChangedEvent;
import atmin.modules.product.dto.StockAdjustmentRequest;
import atmin.modules.product.entity.CatalogStockMovement;
import atmin.modules.product.entity.CatalogVariant;
import atmin.modules.product.repository.CatalogStockMovementRepository;
import atmin.modules.product.repository.CatalogVariantRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class InventoryService {

    private final CatalogVariantRepository catalogVariantRepository;
    private final CatalogStockMovementRepository stockMovementRepository;
    private final ProductInternalApiImpl productInternalApi;
    private final ApplicationEventPublisher eventPublisher;
    private final OutboxService outboxService;

    @Transactional
    public LowStockVariantDto adjustVariantStock(String variantId, StockAdjustmentRequest request, String actorId) {
        CatalogVariant variant = catalogVariantRepository.findByIdForUpdate(variantId)
                .orElseThrow(() -> new ResourceNotFoundException("CatalogVariant", "id", variantId));

        int currentQty = variant.getQuantity() != null ? variant.getQuantity() : 0;
        int newQty;
        if (request.getQuantity() != null) {
            newQty = request.getQuantity();
        } else if (request.getDelta() != null) {
            newQty = currentQty + request.getDelta();
        } else {
            throw new IllegalArgumentException("Cần cung cấp quantity hoặc delta để cập nhật tồn kho");
        }

        if (newQty < 0) {
            throw new IllegalArgumentException("Số lượng tồn kho không được âm");
        }

        int delta = newQty - currentQty;
        variant.setQuantity(newQty);
        catalogVariantRepository.save(variant);

        String reason = (request.getReason() != null && !request.getReason().isBlank())
                ? request.getReason().trim()
                : "ADMIN_ADJUST";
        String refId = (request.getRefId() != null && !request.getRefId().isBlank())
                ? request.getRefId().trim()
                : UUID.randomUUID().toString();

        productInternalApi.recordMovementAndLowStock(variant, delta, reason, "ADMIN_ADJUST", refId, actorId);
        productInternalApi.recordRestockIfBackInStock(variant, currentQty, newQty);
        outboxService.recordAuditEvent(
                actorId,
                "ADJUST_STOCK",
                "CATALOG_VARIANT",
                variant.getId(),
                "Điều chỉnh tồn kho SKU " + variant.getSku() + " (" + currentQty + " -> " + newQty + ")"
        );
        eventPublisher.publishEvent(ProductCatalogChangedEvent.upserted(variant.getProduct().getId()));

        return LowStockVariantDto.builder()
                .variantId(variant.getId())
                .productId(variant.getProduct().getId())
                .productName(variant.getProduct().getName())
                .sku(variant.getSku())
                .size(variant.getSize())
                .color(variant.getColor())
                .quantity(variant.getQuantity())
                .lowStockThreshold(variant.getLowStockThreshold())
                .build();
    }

    @Transactional(readOnly = true)
    public List<LowStockVariantDto> getLowStockVariants() {
        return productInternalApi.getLowStockVariants();
    }

    @Transactional(readOnly = true)
    public Page<CatalogStockMovement> getMovements(String variantId, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 100);
        PageRequest pageable = PageRequest.of(Math.max(page, 0), safeSize);
        if (variantId != null && !variantId.isBlank()) {
            return stockMovementRepository.findByVariantIdOrderByCreatedAtDesc(variantId.trim(), pageable);
        }
        return stockMovementRepository.findAllByOrderByCreatedAtDesc(pageable);
    }
}

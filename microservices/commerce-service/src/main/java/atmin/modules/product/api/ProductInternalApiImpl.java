package atmin.modules.product.api;

import atmin.commerce.infrastructure.OutboxService;
import atmin.common.event.CommerceEvents.LowStockEvent;
import atmin.common.event.CommerceEvents.VariantRestockedEvent;
import atmin.modules.product.catalog.sync.ProductCatalogChangedEvent;
import atmin.modules.product.entity.CatalogStockMovement;
import atmin.modules.product.entity.CatalogVariant;
import atmin.modules.product.entity.Product;
import atmin.modules.product.mapper.ProductMapper;
import atmin.modules.product.repository.CatalogStockMovementRepository;
import atmin.modules.product.repository.CatalogVariantRepository;
import atmin.modules.product.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ProductInternalApiImpl implements ProductInternalApi {

    private final ProductRepository productRepository;
    private final CatalogVariantRepository catalogVariantRepository;
    private final CatalogStockMovementRepository stockMovementRepository;
    private final ProductMapper productMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final OutboxService outboxService;

    @Override
    @Transactional(readOnly = true)
    public ProductDto getProductById(String id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Product not found: " + id));
        return productMapper.toInternalDto(product);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductDto> getProductsByIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) return List.of();
        return productRepository.findByIdIn(ids).stream()
                .map(productMapper::toInternalDto)
                .toList();
    }

    @Override
    @Cacheable(value = "cache:catalog:internal:all")
    @Transactional(readOnly = true)
    public List<ProductDto> getAllProducts() {
        return productRepository.findAll().stream()
                .map(productMapper::toInternalDto)
                .toList();
    }

    @Override
    @Transactional
    public void reduceStock(String productId, String variant, int quantity) {
        reduceStockBatch(List.of(new StockUpdateDto(productId, variant, quantity)));
    }

    @Override
    @Transactional
    public void reduceStockBatch(List<StockUpdateDto> stockUpdates) {
        reserveStockForOrder("BATCH-" + System.currentTimeMillis(), null, stockUpdates);
    }

    @Override
    @Transactional
    public List<StockReservationResult> reserveStockForOrder(String orderId, String actorId, List<StockUpdateDto> stockUpdates) {
        if (stockUpdates == null || stockUpdates.isEmpty()) {
            return List.of();
        }

        // Gộp trùng biến thể và sắp xếp cố định để tránh deadlock khi khóa bi quan nhiều dòng
        Map<String, StockUpdateDto> merged = new LinkedHashMap<>();
        for (StockUpdateDto item : stockUpdates) {
            String key = item.getProductId() + "\u0000" + item.getVariant();
            merged.merge(key, new StockUpdateDto(item.getProductId(), item.getVariant(), item.getQuantity()),
                    (a, b) -> new StockUpdateDto(a.getProductId(), a.getVariant(), a.getQuantity() + b.getQuantity()));
        }

        List<StockUpdateDto> sortedUpdates = merged.values().stream()
                .sorted(Comparator.comparing(StockUpdateDto::getProductId)
                        .thenComparing(StockUpdateDto::getVariant))
                .toList();

        List<StockReservationResult> results = new ArrayList<>();
        for (StockUpdateDto update : sortedUpdates) {
            String[] parsed = Product.parseVariantKey(update.getVariant());
            CatalogVariant variant = catalogVariantRepository
                    .findVariantForUpdate(update.getProductId(), parsed[0], parsed[1])
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Biến thể sản phẩm không tồn tại: " + update.getProductId() + " (" + update.getVariant() + ")"));

            int currentQty = variant.getQuantity() != null ? variant.getQuantity() : 0;
            if (currentQty < update.getQuantity()) {
                throw new IllegalArgumentException("Số lượng tồn kho không đủ: "
                        + variant.getProduct().getName() + " (" + update.getVariant() + ")");
            }

            int newQty = currentQty - update.getQuantity();
            variant.setQuantity(newQty);
            catalogVariantRepository.save(variant);

            recordMovementAndLowStock(variant, -update.getQuantity(), "ORDER_RESERVE", "ORDER", orderId, actorId);

            results.add(StockReservationResult.builder()
                    .productId(update.getProductId())
                    .variant(update.getVariant())
                    .variantId(variant.getId())
                    .sku(variant.getSku())
                    .build());
        }

        List<String> productIds = sortedUpdates.stream()
                .map(StockUpdateDto::getProductId)
                .distinct()
                .toList();
        eventPublisher.publishEvent(ProductCatalogChangedEvent.upserted(productIds));
        return results;
    }

    @Override
    @Transactional
    public void increaseStock(String productId, String variant, int quantity) {
        releaseStockForOrder(productId, variant, quantity,
                "MANUAL_RESTOCK", "SYSTEM", productId + "-" + System.nanoTime(), null);
    }

    @Override
    @Transactional
    public void releaseStockForOrder(String productId, String variantKey, int quantity,
                                     String reason, String refType, String refId, String actorId) {
        if (quantity <= 0) {
            return;
        }
        String[] parsed = Product.parseVariantKey(variantKey);
        CatalogVariant variant = catalogVariantRepository.findVariantForUpdate(productId, parsed[0], parsed[1])
                .orElse(null);

        if (variant == null) {
            Product product = productRepository.findById(productId)
                    .orElseThrow(() -> new RuntimeException("Product not found: " + productId));
            product.addOrIncrementVariant(variantKey, quantity);
            productRepository.save(product);
            variant = catalogVariantRepository.findVariantForUpdate(productId, parsed[0], parsed[1]).orElse(null);
            recordRestockIfBackInStock(variant, 0, quantity);
        } else {
            if (stockMovementRepository.existsByReasonAndRefTypeAndRefIdAndVariantId(reason, refType, refId, variant.getId())) {
                return;
            }
            int previousQty = variant.getQuantity() != null ? variant.getQuantity() : 0;
            int newQty = previousQty + quantity;
            variant.setQuantity(newQty);
            catalogVariantRepository.save(variant);
            recordRestockIfBackInStock(variant, previousQty, newQty);
        }

        if (variant != null && !stockMovementRepository.existsByReasonAndRefTypeAndRefIdAndVariantId(reason, refType, refId, variant.getId())) {
            stockMovementRepository.save(CatalogStockMovement.builder()
                    .variantId(variant.getId())
                    .delta(quantity)
                    .reason(reason)
                    .refType(refType)
                    .refId(refId)
                    .actorId(actorId)
                    .build());
        }
        eventPublisher.publishEvent(ProductCatalogChangedEvent.upserted(productId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<LowStockVariantDto> getLowStockVariants() {
        return catalogVariantRepository.findLowStockVariants().stream()
                .map(v -> LowStockVariantDto.builder()
                        .variantId(v.getId())
                        .productId(v.getProduct().getId())
                        .productName(v.getProduct().getName())
                        .sku(v.getSku())
                        .size(v.getSize())
                        .color(v.getColor())
                        .quantity(v.getQuantity())
                        .lowStockThreshold(v.getLowStockThreshold())
                        .build())
                .toList();
    }

    public void recordMovementAndLowStock(CatalogVariant variant, int delta, String reason,
                                          String refType, String refId, String actorId) {
        if (!stockMovementRepository.existsByReasonAndRefTypeAndRefIdAndVariantId(reason, refType, refId, variant.getId())) {
            stockMovementRepository.save(CatalogStockMovement.builder()
                    .variantId(variant.getId())
                    .delta(delta)
                    .reason(reason)
                    .refType(refType)
                    .refId(refId)
                    .actorId(actorId)
                    .build());
        }
        int qty = variant.getQuantity() != null ? variant.getQuantity() : 0;
        int threshold = variant.getLowStockThreshold() != null ? variant.getLowStockThreshold() : 5;
        if (delta < 0 && qty <= threshold) {
            outboxService.recordCommerceEvent(
                    "VARIANT",
                    variant.getId(),
                    "LOW_STOCK",
                    new LowStockEvent(
                            variant.getProduct().getId(),
                            variant.getId(),
                            variant.getSku(),
                            variant.getSize(),
                            variant.getColor(),
                            qty,
                            threshold
                    ));
        }
    }

    public void recordRestockIfBackInStock(CatalogVariant variant, int previousQty, int newQty) {
        if (variant == null || previousQty > 0 || newQty <= 0) {
            return;
        }
        String productId = variant.getProduct() != null ? variant.getProduct().getId() : null;
        String productName = variant.getProduct() != null ? variant.getProduct().getName() : null;
        outboxService.recordCommerceEvent(
                "VARIANT",
                variant.getId(),
                "VARIANT_RESTOCKED",
                new VariantRestockedEvent(
                        productId,
                        productName,
                        variant.getId(),
                        variant.getSku(),
                        variant.getSize(),
                        variant.getColor(),
                        previousQty,
                        newQty
                ));
    }
}

package atmin.modules.product.api;

import atmin.modules.product.catalog.sync.ProductCatalogChangedEvent;
import atmin.modules.product.entity.Product;
import atmin.modules.product.mapper.ProductMapper;
import atmin.modules.product.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ProductInternalApiImpl implements ProductInternalApi {

    private final ProductRepository productRepository;
    private final ProductMapper productMapper;
    private final ApplicationEventPublisher eventPublisher;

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
    @Cacheable(value = "products:internal:all")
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
        if (stockUpdates == null || stockUpdates.isEmpty()) return;

        // Sort deterministically by (productId, variant) to prevent multi-row lock deadlocks
        List<StockUpdateDto> sortedUpdates = stockUpdates.stream()
                .sorted(Comparator.comparing(StockUpdateDto::getProductId)
                        .thenComparing(StockUpdateDto::getVariant))
                .toList();

        for (StockUpdateDto update : sortedUpdates) {
            int updated = productRepository.decrementStockAtomic(
                    update.getProductId(), update.getVariant(), update.getQuantity());
            if (updated == 0) {
                throw new RuntimeException("Số lượng tồn kho không đủ hoặc phân loại không tồn tại: "
                        + update.getProductId() + " (" + update.getVariant() + ")");
            }
        }

        List<String> productIds = sortedUpdates.stream()
                .map(StockUpdateDto::getProductId)
                .distinct()
                .toList();
        eventPublisher.publishEvent(ProductCatalogChangedEvent.upserted(productIds));
    }

    @Override
    @Transactional
    public void increaseStock(String productId, String variant, int quantity) {
        int updated = productRepository.incrementStockAtomic(productId, variant, quantity);
        if (updated == 0) {
            Product product = productRepository.findById(productId)
                    .orElseThrow(() -> new RuntimeException("Product not found: " + productId));
            if (product.getStock() == null) {
                product.setStock(new HashMap<>());
            }
            int currentStock = product.getStock().getOrDefault(variant, 0);
            product.getStock().put(variant, currentStock + quantity);
            productRepository.save(product);
        }
        eventPublisher.publishEvent(ProductCatalogChangedEvent.upserted(productId));
    }
}

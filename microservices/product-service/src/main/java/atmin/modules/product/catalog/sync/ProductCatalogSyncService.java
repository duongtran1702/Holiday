package atmin.modules.product.catalog.sync;

import atmin.modules.product.catalog.document.ProductCatalogDocument;
import atmin.modules.product.catalog.repository.ProductCatalogRepository;
import atmin.modules.product.entity.Product;
import atmin.modules.product.mapper.ProductMapper;
import atmin.modules.product.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProductCatalogSyncService {

    public static final String SYNC_TOPIC = "product-catalog-sync-topic";
    private static final List<String> CACHE_NAMES = List.of(
            "products:detail", "products:colors", "products:all", "products:internal:all"
    );

    private final ProductRepository productRepository;
    private final ProductCatalogRepository productCatalogRepository;
    private final ProductMapper productMapper;
    private final CacheManager cacheManager;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onProductCatalogChanged(ProductCatalogChangedEvent event) {
        if (event.productIds() == null || event.productIds().isEmpty()) {
            return;
        }
        try {
            kafkaTemplate.send(SYNC_TOPIC, event.productIds().getFirst(), event);
        } catch (Exception ex) {
            log.warn("[CQRS Sync] Kafka unavailable, applying direct MongoDB sync for {}: {}",
                    event.productIds(), ex.getMessage());
            applySync(event);
        }
    }

    @KafkaListener(topics = SYNC_TOPIC, groupId = "product-catalog-sync-group")
    @Transactional(readOnly = true)
    public void handleCatalogSync(ProductCatalogChangedEvent event) {
        applySync(event);
    }

    @Transactional(readOnly = true)
    public void backfillIfEmpty() {
        if (productCatalogRepository.count() > 0) {
            return;
        }
        List<Product> products = productRepository.findAll();
        if (products.isEmpty()) {
            return;
        }
        List<ProductCatalogDocument> docs = products.stream().map(productMapper::toCatalogDocument).toList();
        productCatalogRepository.saveAll(docs);
        evictReadCaches();
        log.info("[CQRS Sync] Backfilled {} products from MySQL into MongoDB products_catalog.", docs.size());
    }

    private void applySync(ProductCatalogChangedEvent event) {
        if (event == null || event.productIds() == null || event.productIds().isEmpty()) {
            return;
        }
        if (event.deleted()) {
            productCatalogRepository.deleteAllById(event.productIds());
        } else {
            List<Product> products = productRepository.findByIdIn(event.productIds());
            if (!products.isEmpty()) {
                productCatalogRepository.saveAll(products.stream().map(productMapper::toCatalogDocument).toList());
            }
        }
        // Evict caches only after the MongoDB read model reflects the write
        evictReadCaches();
    }

    private void evictReadCaches() {
        for (String cacheName : CACHE_NAMES) {
            Cache cache = cacheManager.getCache(cacheName);
            if (cache != null) {
                cache.clear();
            }
        }
    }
}

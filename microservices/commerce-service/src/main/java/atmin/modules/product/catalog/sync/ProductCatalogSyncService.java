package atmin.modules.product.catalog.sync;

import atmin.modules.product.catalog.document.ProductCatalogDocument;
import atmin.modules.product.catalog.repository.ProductCatalogRepository;
import atmin.modules.product.entity.CatalogProductImage;
import atmin.modules.product.entity.Product;
import atmin.modules.product.mapper.ProductMapper;
import atmin.modules.product.repository.CatalogProductImageRepository;
import atmin.modules.product.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProductCatalogSyncService {

    public static final String SYNC_TOPIC = "product-catalog-sync-topic";
    private static final List<String> CACHE_NAMES = List.of(
            "cache:catalog:detail", "cache:catalog:all",
            "cache:catalog:internal:all", "cache:dashboard"
    );

    private final ProductRepository productRepository;
    private final ProductCatalogRepository productCatalogRepository;
    private final CatalogProductImageRepository productImageRepository;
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
        List<ProductCatalogDocument> docs = toCatalogDocuments(products);
        productCatalogRepository.saveAll(docs);
        evictReadCaches();
        log.info("[CQRS Sync] Backfilled {} products from MySQL into MongoDB products_catalog.", docs.size());
    }

    @Scheduled(fixedDelay = 300_000)
    @Transactional(readOnly = true)
    public void reconcileMongoWithMysql() {
        try {
            List<Product> mysqlProducts = productRepository.findAll();
            Map<String, ProductCatalogDocument> mongoMap = productCatalogRepository.findAll().stream()
                    .collect(Collectors.toMap(ProductCatalogDocument::getId, Function.identity(), (a, b) -> a));

            Map<String, List<String>> imagesByProduct = loadImagesByProduct(mysqlProducts);
            List<ProductCatalogDocument> toUpsert = new ArrayList<>();
            for (Product product : mysqlProducts) {
                ProductCatalogDocument expected = productMapper.toCatalogDocument(product, imagesByProduct.get(product.getId()));
                ProductCatalogDocument existing = mongoMap.get(product.getId());
                if (existing == null || isDrifted(expected, existing)) {
                    toUpsert.add(expected);
                }
            }

            Set<String> mysqlIds = mysqlProducts.stream().map(Product::getId).collect(Collectors.toSet());
            List<String> staleIds = mongoMap.keySet().stream()
                    .filter(id -> !mysqlIds.contains(id))
                    .toList();

            if (!toUpsert.isEmpty()) {
                productCatalogRepository.saveAll(toUpsert);
            }
            if (!staleIds.isEmpty()) {
                productCatalogRepository.deleteAllById(staleIds);
            }
            if (!toUpsert.isEmpty() || !staleIds.isEmpty()) {
                evictReadCaches();
                log.info("[CQRS Reconcile] Đã đối soát Mongo ↔ MySQL: cập nhật={}, xóa={}", toUpsert.size(), staleIds.size());
            }
        } catch (Exception ex) {
            log.warn("[CQRS Reconcile] Bỏ qua chu kỳ đối soát Mongo ↔ MySQL do lỗi kết nối: {}", ex.getMessage());
        }
    }

    private boolean isDrifted(ProductCatalogDocument expected, ProductCatalogDocument actual) {
        return !Objects.equals(expected.getName(), actual.getName())
                || !Objects.equals(expected.getCategory(), actual.getCategory())
                || !Objects.equals(expected.getCategories(), actual.getCategories())
                || !Objects.equals(expected.getBadge(), actual.getBadge())
                || !Objects.equals(expected.getBadges(), actual.getBadges())
                || !Objects.equals(expected.getMaterial(), actual.getMaterial())
                || !Objects.equals(expected.getImage(), actual.getImage())
                || !Objects.equals(expected.getImages(), actual.getImages())
                || !Objects.equals(expected.getPrice(), actual.getPrice())
                || !Objects.equals(expected.getSalePrice(), actual.getSalePrice())
                || !Objects.equals(expected.getStatus(), actual.getStatus())
                || !Objects.equals(expected.getAvailableFrom(), actual.getAvailableFrom())
                || !Objects.equals(expected.getColors(), actual.getColors())
                || !Objects.equals(expected.getSizes(), actual.getSizes())
                || !Objects.equals(expected.getStock(), actual.getStock())
                || !Objects.equals(expected.getUpdatedAt(), actual.getUpdatedAt());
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
                productCatalogRepository.saveAll(toCatalogDocuments(products));
            }
        }
        evictReadCaches();
    }

    private List<ProductCatalogDocument> toCatalogDocuments(List<Product> products) {
        Map<String, List<String>> imagesByProduct = loadImagesByProduct(products);
        return products.stream()
                .map(p -> productMapper.toCatalogDocument(p, imagesByProduct.get(p.getId())))
                .toList();
    }

    private Map<String, List<String>> loadImagesByProduct(List<Product> products) {
        if (products == null || products.isEmpty()) {
            return Map.of();
        }
        List<String> ids = products.stream().map(Product::getId).toList();
        Map<String, List<String>> imagesByProduct = new HashMap<>();
        for (CatalogProductImage img : productImageRepository.findByProductIdInOrderBySortOrderAsc(ids)) {
            imagesByProduct.computeIfAbsent(img.getProductId(), k -> new ArrayList<>()).add(img.getUrl());
        }
        return imagesByProduct;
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

package atmin.modules.product.catalog.sync;

import java.util.List;

public record ProductCatalogChangedEvent(List<String> productIds, boolean deleted) {

    public static ProductCatalogChangedEvent upserted(String productId) {
        return new ProductCatalogChangedEvent(List.of(productId), false);
    }

    public static ProductCatalogChangedEvent upserted(List<String> productIds) {
        return new ProductCatalogChangedEvent(productIds, false);
    }

    public static ProductCatalogChangedEvent deleted(String productId) {
        return new ProductCatalogChangedEvent(List.of(productId), true);
    }
}

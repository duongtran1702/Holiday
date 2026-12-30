package atmin.modules.product.api;

import java.util.List;

public interface ProductInternalApi {
    ProductDto getProductById(String id);
    List<ProductDto> getProductsByIds(List<String> ids);
    List<ProductDto> getAllProducts();

    void reduceStock(String productId, String variant, int quantity);
    void reduceStockBatch(List<StockUpdateDto> stockUpdates);
    List<StockReservationResult> reserveStockForOrder(String orderId, String actorId, List<StockUpdateDto> stockUpdates);

    void increaseStock(String productId, String variant, int quantity);
    void releaseStockForOrder(String productId, String variant, int quantity,
                              String reason, String refType, String refId, String actorId);
    List<LowStockVariantDto> getLowStockVariants();
}

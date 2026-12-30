package atmin.modules.product.api;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LowStockVariantDto {
    private String variantId;
    private String productId;
    private String productName;
    private String sku;
    private String size;
    private String color;
    private Integer quantity;
    private Integer lowStockThreshold;
}

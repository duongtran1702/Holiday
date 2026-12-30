package atmin.modules.product.api;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StockUpdateDto {
    private String productId;
    private String variant;
    private int quantity;

    public static String buildVariantKey(String size, String color) {
        String s = size != null ? size.trim() : "";
        String c = color != null ? color.trim() : "";
        return c.isEmpty() ? s : s + "-" + c;
    }
}

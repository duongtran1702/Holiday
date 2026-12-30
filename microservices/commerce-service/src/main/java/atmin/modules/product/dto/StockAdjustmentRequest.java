package atmin.modules.product.dto;

import lombok.Data;

@Data
public class StockAdjustmentRequest {
    private Integer delta;
    private Integer quantity;
    private String reason;
    private String refId;
}

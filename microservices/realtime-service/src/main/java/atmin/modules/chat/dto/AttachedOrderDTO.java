package atmin.modules.chat.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttachedOrderDTO {
    private String orderId;
    private Long orderCode;
    private String status;
    private String paymentStatus;
    private String paymentMethod;
    private BigDecimal totalAmount;
    private String createdAt;
    private Integer itemCount;
    private List<AttachedOrderItemDTO> items;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AttachedOrderItemDTO {
        private String productId;
        private String productName;
        private String productImageUrl;
        private String selectedSize;
        private String selectedColor;
        private Integer quantity;
        private BigDecimal price;
    }
}

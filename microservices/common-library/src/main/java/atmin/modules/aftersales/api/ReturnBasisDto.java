package atmin.modules.aftersales.api;

import atmin.modules.order.entity.OrderStatus;
import atmin.modules.order.entity.ShippingStatus;
import atmin.modules.payment.entity.PaymentMethod;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReturnBasisDto {
    private String orderId;
    private Long orderCode;
    private String userId;
    private OrderStatus orderStatus;
    private ShippingStatus shippingStatus;
    private PaymentMethod paymentMethod;
    private BigDecimal subtotal;
    private BigDecimal discountAmount;
    private BigDecimal shippingFee;
    private BigDecimal totalAmount;
    private LocalDateTime deliveredAt;
    private List<OrderLineBasis> items;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderLineBasis {
        private String orderItemId;
        private String productId;
        private String productName;
        private String imageUrl;
        private String selectedSize;
        private String selectedColor;
        private BigDecimal unitPrice;
        private Integer purchasedQuantity;
    }
}

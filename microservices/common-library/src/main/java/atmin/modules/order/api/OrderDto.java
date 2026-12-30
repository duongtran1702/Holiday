package atmin.modules.order.api;

import atmin.modules.order.entity.OrderStatus;
import atmin.modules.payment.entity.PaymentMethod;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderDto {
    private String id;
    private Long orderCode;
    private String userId;
    private BigDecimal subtotal;
    private BigDecimal discountAmount;
    private BigDecimal shippingFee;
    private BigDecimal totalAmount;
    private OrderStatus status;
    private String paymentStatus;
    private PaymentMethod paymentMethod;
    private LocalDateTime paymentExpiresAt;
    private LocalDateTime deliveredAt;
    private atmin.modules.order.entity.ShippingStatus shippingStatus;
    private java.time.LocalDate estimatedDeliveryDate;
}

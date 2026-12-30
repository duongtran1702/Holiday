package atmin.modules.order.api;

import atmin.modules.order.entity.OrderStatus;
import atmin.modules.order.entity.ShippingStatus;
import atmin.modules.payment.entity.PaymentMethod;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OrderSummaryDto {
    private String id;
    private Long orderCode;
    private String userId;
    private BigDecimal totalAmount;
    private OrderStatus status;
    private String paymentStatus;
    private PaymentMethod paymentMethod;
    private ShippingStatus shippingStatus;
    private LocalDate estimatedDeliveryDate;
    private LocalDateTime createdAt;
    private String customerName;
    private String customerEmail;
    private String customerPhone;
    private String fallbackPhone;
}

package atmin.modules.order.dto;

import atmin.modules.order.entity.Order;
import atmin.modules.order.entity.OrderStatus;
import atmin.modules.order.entity.ShippingStatus;
import atmin.modules.payment.entity.PaymentMethod;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Data
@Builder
public class OrderResponse {
    private String id;
    private Long orderCode;
    private BigDecimal subtotal;
    private BigDecimal discountAmount;
    private BigDecimal shippingFee;
    private BigDecimal totalAmount;
    private OrderStatus status;
    private String paymentStatus;
    private PaymentMethod paymentMethod;
    private String paymentUrl;
    private LocalDateTime paymentExpiresAt;
    private LocalDateTime deliveredAt;
    private LocalDateTime createdAt;
    private ShippingStatus shippingStatus;
    private LocalDate estimatedDeliveryDate;
    private List<OrderItemResponse> items;

    private String customerName;
    private String customerEmail;
    private String customerPhone;

    public static OrderResponse fromEntity(Order order, String paymentUrl, String customerName, String customerEmail, String customerPhone) {
        List<OrderItemResponse> itemResponses = null;
        if (order.getOrderItems() != null) {
            itemResponses = order.getOrderItems().stream()
                    .map(OrderItemResponse::fromEntity)
                    .collect(Collectors.toList());
        }

        return OrderResponse.builder()
                .id(order.getId())
                .orderCode(order.getOrderCode())
                .subtotal(order.getSubtotal())
                .discountAmount(order.getDiscountAmount())
                .shippingFee(order.getShippingFee())
                .totalAmount(order.getTotalAmount())
                .status(order.getStatus())
                .paymentStatus(order.getPaymentStatus())
                .paymentMethod(order.getPaymentMethod())
                .paymentUrl(paymentUrl != null ? paymentUrl : order.getPaymentUrl())
                .paymentExpiresAt(order.getPaymentExpiresAt())
                .deliveredAt(order.getDeliveredAt())
                .shippingStatus(order.getShippingStatus())
                .estimatedDeliveryDate(order.getEstimatedDeliveryDate())
                .createdAt(order.getCreatedAt())
                .items(itemResponses)
                .customerName(customerName)
                .customerEmail(customerEmail)
                .customerPhone(customerPhone)
                .build();
    }
}

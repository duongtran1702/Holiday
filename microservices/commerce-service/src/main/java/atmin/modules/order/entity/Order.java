package atmin.modules.order.entity;

import atmin.core.base.BaseEntity;

import atmin.modules.payment.entity.PaymentMethod;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "ordering_orders",
        indexes = {
                @Index(name = "idx_orders_user_created", columnList = "user_id, created_at"),
                @Index(name = "idx_orders_status_created", columnList = "status, created_at"),
                @Index(name = "idx_orders_email_status", columnList = "email_status"),
                @Index(name = "idx_ordering_status_expires", columnList = "status, payment_expires_at")
        },
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_ordering_user_idempotency", columnNames = {"user_id", "idempotency_key"})
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE ordering_orders SET deleted_at = NOW() WHERE id = ?")
@SQLRestriction("deleted_at IS NULL")
public class Order extends BaseEntity {

    @Id
    @Column(length = 36)
    private String id;

    // Unique numeric code for PayOS
    @Column(name = "order_code", unique = true, nullable = false)
    private Long orderCode;

    @Column(name = "idempotency_key", unique = true, length = 100)
    private String idempotencyKey;

    @Column(name = "payment_url", length = 500)
    private String paymentUrl;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(precision = 15, scale = 0)
    private BigDecimal subtotal;

    @Column(name = "discount_amount", precision = 15, scale = 0)
    @Builder.Default
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "shipping_fee", precision = 15, scale = 0)
    @Builder.Default
    private BigDecimal shippingFee = BigDecimal.ZERO;

    @Column(name = "total_amount", nullable = false)
    private BigDecimal totalAmount;

    @Column(name = "voucher_code", length = 50)
    private String voucherCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private OrderStatus status;

    @Column(name = "payment_status", nullable = false, length = 20)
    @Builder.Default
    private String paymentStatus = "UNPAID"; // UNPAID, PAID, REFUND_PENDING, REFUNDED

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false)
    private PaymentMethod paymentMethod;

    @Column(name = "payment_expires_at")
    private LocalDateTime paymentExpiresAt;

    @Column(name = "shipping_address")
    private String shippingAddress;

    @Column(name = "phone_number")
    private String phoneNumber;

    @Transient
    private List<OrderItem> orderItems;

    @Enumerated(EnumType.STRING)
    @Column(name = "shipping_status", nullable = false)
    @Builder.Default
    private ShippingStatus shippingStatus = ShippingStatus.NOT_SHIPPED;

    @Column(name = "estimated_delivery_date")
    private LocalDate estimatedDeliveryDate;

    @Column(name = "delivered_at")
    private LocalDateTime deliveredAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "email_status")
    @Builder.Default
    private EmailStatus emailStatus = EmailStatus.PENDING;

    @Column(name = "email_retry_count", nullable = false)
    @Builder.Default
    private int emailRetryCount = 0;

    @PrePersist
    public void ensureId() {
        if (this.id == null) {
            this.id = UUID.randomUUID().toString();
        }
    }
}

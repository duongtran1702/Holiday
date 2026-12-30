package atmin.modules.payment.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "payment_anomalies", indexes = {
        @Index(name = "idx_payment_anomalies_resolved", columnList = "resolved, created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentAnomaly {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "order_code", nullable = false)
    private Long orderCode;

    @Column(name = "expected_amount", nullable = false, precision = 15, scale = 0)
    private BigDecimal expectedAmount;

    @Column(name = "received_amount", nullable = false, precision = 15, scale = 0)
    private BigDecimal receivedAmount;

    @Column(nullable = false, length = 50)
    private String type;

    @Column(nullable = false)
    @Builder.Default
    private Boolean resolved = false;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    public void ensureId() {
        if (this.id == null) {
            this.id = UUID.randomUUID().toString();
        }
    }
}

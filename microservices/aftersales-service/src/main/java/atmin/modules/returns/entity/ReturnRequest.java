package atmin.modules.returns.entity;

import atmin.core.base.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "returns_requests", indexes = {
        @Index(name = "idx_ret_user", columnList = "user_id"),
        @Index(name = "idx_ret_order", columnList = "order_id"),
        @Index(name = "idx_ret_status", columnList = "status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReturnRequest extends BaseEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "order_id", nullable = false, length = 36)
    private String orderId;

    @Column(name = "order_code", nullable = false)
    private Long orderCode;

    @Column(name = "user_id", nullable = false, length = 36)
    private String userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private ReturnStatus status = ReturnStatus.REQUESTED;

    @Column(length = 20)
    private String resolution;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason_code", nullable = false, length = 30)
    private ReturnReasonCode reasonCode;

    @Column(length = 500)
    private String note;

    @Column(name = "refund_amount", precision = 15, scale = 0)
    private BigDecimal refundAmount;

    @Column(name = "refund_bank_info", length = 500)
    private String refundBankInfo;

    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    @Column(name = "handled_by", length = 36)
    private String handledBy;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "returns_photos", joinColumns = @JoinColumn(name = "return_request_id"))
    @Column(name = "photo_url", length = 500)
    @Builder.Default
    private List<String> photoUrls = new ArrayList<>();

    @PrePersist
    public void ensureId() {
        if (this.id == null) {
            this.id = UUID.randomUUID().toString();
        }
    }
}

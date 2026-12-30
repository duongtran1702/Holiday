package atmin.modules.product.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "catalog_stock_movements", uniqueConstraints = {
        @UniqueConstraint(name = "uk_stock_movement_ref", columnNames = {"reason", "ref_type", "ref_id", "variant_id"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CatalogStockMovement {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "variant_id", nullable = false, length = 36)
    private String variantId;

    @Column(nullable = false)
    private Integer delta;

    @Column(nullable = false, length = 50)
    private String reason;

    @Column(name = "ref_type", nullable = false, length = 50)
    private String refType;

    @Column(name = "ref_id", nullable = false, length = 100)
    private String refId;

    @Column(name = "actor_id", length = 36)
    private String actorId;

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

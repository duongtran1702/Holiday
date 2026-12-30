package atmin.modules.wishlist.entity;

import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "wishlist_items", uniqueConstraints = {
        @UniqueConstraint(name = "uk_wishlist_user_prod_variant", columnNames = {"user_id", "product_id", "size", "color"})
}, indexes = {
        @Index(name = "idx_wishlist_user_created", columnList = "user_id, created_at"),
        @Index(name = "idx_wishlist_stock_watch", columnList = "product_id, size, color, notify_stock, created_at"),
        @Index(name = "idx_wishlist_price_watch", columnList = "product_id, notify_price")
})
@EntityListeners(AuditingEntityListener.class)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WishlistItem {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "user_id", nullable = false, length = 36)
    private String userId;

    @Column(name = "product_id", nullable = false, length = 36)
    private String productId;

    @Column(nullable = false, length = 50)
    @Builder.Default
    private String size = "";

    @Column(nullable = false, length = 50)
    @Builder.Default
    private String color = "";

    @Column(name = "notify_stock", nullable = false)
    @Builder.Default
    private boolean notifyStock = false;

    @Column(name = "notify_price", nullable = false)
    @Builder.Default
    private boolean notifyPrice = true;

    @Column(name = "price_at_save", nullable = false, precision = 19, scale = 2)
    private BigDecimal priceAtSave;

    @Column(name = "last_notified_price", precision = 19, scale = 2)
    private BigDecimal lastNotifiedPrice;

    @Column(name = "last_stock_notified_at")
    private LocalDateTime lastStockNotifiedAt;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    public void ensureDefaults() {
        if (this.id == null) {
            this.id = UUID.randomUUID().toString();
        }
        LocalDateTime now = LocalDateTime.now();
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        if (this.updatedAt == null) {
            this.updatedAt = now;
        }
    }
}

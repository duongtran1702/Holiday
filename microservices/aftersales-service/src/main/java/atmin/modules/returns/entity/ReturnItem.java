package atmin.modules.returns.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "returns_items", indexes = @Index(name = "idx_ret_item_req", columnList = "return_request_id"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReturnItem {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "return_request_id", nullable = false, length = 36)
    private String returnRequestId;

    @Column(name = "order_item_id", nullable = false, length = 36)
    private String orderItemId;

    @Column(name = "product_id", nullable = false, length = 36)
    private String productId;

    @Column(name = "variant_id", length = 36)
    private String variantId;

    @Column(name = "product_name", nullable = false)
    private String productName;

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    @Column(name = "size", length = 20)
    private String selectedSize;

    @Column(name = "color", length = 50)
    private String selectedColor;

    @Column(name = "unit_price", nullable = false, precision = 15, scale = 0)
    private BigDecimal unitPrice;

    @Column(name = "discount_share", precision = 15, scale = 0)
    @Builder.Default
    private BigDecimal discountShare = BigDecimal.ZERO;

    @Column(nullable = false)
    private Integer quantity;

    @Enumerated(EnumType.STRING)
    @Column(name = "item_condition", length = 20)
    private ItemCondition condition;

    @PrePersist
    public void ensureId() {
        if (this.id == null) {
            this.id = UUID.randomUUID().toString();
        }
    }
}

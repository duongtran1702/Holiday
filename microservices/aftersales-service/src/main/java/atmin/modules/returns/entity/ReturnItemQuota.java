package atmin.modules.returns.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.*;

@Entity
@Table(name = "returns_item_quotas")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReturnItemQuota {

    @Id
    @Column(name = "order_item_id", length = 36)
    private String orderItemId;

    @Column(name = "purchased_quantity", nullable = false)
    private int purchasedQuantity;

    @Column(name = "returned_quantity", nullable = false)
    @Builder.Default
    private int returnedQuantity = 0;
}

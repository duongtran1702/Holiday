package atmin.modules.product.entity;

import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

@Entity
@Table(name = "catalog_size_charts", uniqueConstraints = {
        @UniqueConstraint(name = "uk_size_chart_prod_size", columnNames = {"product_id", "size"})
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CatalogSizeChart {

    @Id
    @Column(length = 36)
    private String id;

    @Column(name = "product_id", nullable = false, length = 36)
    private String productId;

    @Column(nullable = false, length = 20)
    private String size;

    @Column(name = "chest_min")
    private Integer chestMin;

    @Column(name = "chest_max")
    private Integer chestMax;

    @Column(name = "waist_min")
    private Integer waistMin;

    @Column(name = "waist_max")
    private Integer waistMax;

    @Column(name = "hip_min")
    private Integer hipMin;

    @Column(name = "hip_max")
    private Integer hipMax;

    @Column(name = "height_min")
    private Integer heightMin;

    @Column(name = "height_max")
    private Integer heightMax;

    @Column(name = "weight_min")
    private Integer weightMin;

    @Column(name = "weight_max")
    private Integer weightMax;

    @PrePersist
    public void ensureId() {
        if (this.id == null) {
            this.id = UUID.randomUUID().toString();
        }
    }
}

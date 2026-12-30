package atmin.modules.product.catalog.document;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.TextIndexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * CQRS Read Model for products stored as a single denormalized MongoDB document,
 * eliminating JPA @ElementCollection joins on catalog reads.
 */
@Document(collection = "products_catalog")
@CompoundIndexes({
        @CompoundIndex(name = "idx_catalog_status_cat_created", def = "{'status': 1, 'category': 1, 'createdAt': -1}"),
        @CompoundIndex(name = "idx_catalog_status_cat_price", def = "{'status': 1, 'category': 1, 'price': 1}"),
        @CompoundIndex(name = "idx_catalog_status_rating", def = "{'status': 1, 'rating': -1}")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductCatalogDocument {

    @Id
    private String id;

    @TextIndexed(weight = 3)
    private String name;

    @TextIndexed(weight = 2)
    private String category;

    private List<String> categories;

    private BigDecimal price;
    private BigDecimal salePrice;

    @TextIndexed(weight = 1)
    private String material;

    private Double rating;
    private Integer reviews;
    private String image;
    private List<String> images;
    private String badge;
    private List<String> badges;
    private String status;
    private LocalDateTime availableFrom;
    private Set<String> colors;
    private Set<String> sizes;
    private Map<String, Integer> stock;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

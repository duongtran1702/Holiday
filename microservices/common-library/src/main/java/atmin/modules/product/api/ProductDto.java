package atmin.modules.product.api;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;
import java.math.BigDecimal;
import java.util.Set;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductDto {
    private String id;
    private String name;
    private String category;
    private List<String> categories;
    private BigDecimal price;
    private BigDecimal salePrice;
    private String material;
    private Double rating;
    private Integer reviews;
    private String image;
    private String badge;
    private List<String> badges;
    private String status;
    private Set<String> colors;
    private Set<String> sizes;
    private Map<String, Integer> stock;

    public BigDecimal resolveEffectivePrice() {
        if (salePrice != null && price != null
                && salePrice.compareTo(BigDecimal.ZERO) > 0
                && salePrice.compareTo(price) < 0) {
            return salePrice;
        }
        return price != null ? price : BigDecimal.ZERO;
    }
}

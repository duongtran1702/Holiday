package atmin.modules.product.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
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
    private Integer discountPercent;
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
    private List<SizeChartDto> sizeCharts;
}

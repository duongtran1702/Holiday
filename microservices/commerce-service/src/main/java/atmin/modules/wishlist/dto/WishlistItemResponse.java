package atmin.modules.wishlist.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WishlistItemResponse {
    private String id;
    private String productId;
    private String productName;
    private String category;
    private String image;
    private String status;
    private String size;
    private String color;
    private int availableStock;
    private boolean inStock;
    private BigDecimal originalPrice;
    private BigDecimal salePrice;
    private BigDecimal currentPrice;
    private int discountPercent;
    private BigDecimal priceAtSave;
    private boolean priceDropped;
    private BigDecimal priceDropAmount;
    private boolean notifyStock;
    private boolean notifyPrice;
    private LocalDateTime lastStockNotifiedAt;
    private LocalDateTime createdAt;
    private Set<String> availableSizes;
    private Set<String> availableColors;
    private Map<String, Integer> stock;
}

package atmin.modules.product.entity;

import atmin.core.base.BaseEntity;
import atmin.modules.product.api.StockUpdateDto;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.SQLDelete;
import org.hibernate.annotations.SQLRestriction;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.*;

@Entity
@Table(name = "catalog_products", indexes = {
        @Index(name = "idx_products_status_category_created", columnList = "status, category, created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@SQLDelete(sql = "UPDATE catalog_products SET deleted_at = NOW() WHERE id = ?")
@SQLRestriction("deleted_at IS NULL")
public class Product extends BaseEntity {

    @Id
    @Column(length = 36)
    private String id;

    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    private String category;
    private BigDecimal price;

    @Column(name = "sale_price")
    private BigDecimal salePrice;

    private String material;
    private Double rating;
    private Integer reviews;
    private String image;
    private String badge;

    @Builder.Default
    private String status = "ACTIVE"; // DRAFT, ACTIVE, ARCHIVED

    @Column(name = "available_from")
    private LocalDateTime availableFrom;

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private Set<CatalogVariant> variants = new LinkedHashSet<>();

    @PrePersist
    public void ensureId() {
        if (this.id == null) {
            this.id = UUID.randomUUID().toString();
        }
    }

    public BigDecimal resolveEffectivePrice() {
        return resolveEffectivePrice(this.price, this.salePrice);
    }

    public int calculateDiscountPercent() {
        return calculateDiscountPercent(this.price, this.salePrice);
    }

    public static BigDecimal resolveEffectivePrice(BigDecimal price, BigDecimal salePrice) {
        if (isValidSale(price, salePrice)) {
            return salePrice;
        }
        return price != null ? price : BigDecimal.ZERO;
    }

    public static int calculateDiscountPercent(BigDecimal price, BigDecimal salePrice) {
        if (!isValidSale(price, salePrice)) {
            return 0;
        }
        BigDecimal discount = price.subtract(salePrice);
        int pct = discount.multiply(BigDecimal.valueOf(100))
                .divide(price, 0, RoundingMode.HALF_UP)
                .intValue();
        return Math.max(pct, 1);
    }

    public static boolean isValidSale(BigDecimal price, BigDecimal salePrice) {
        return price != null && salePrice != null
                && salePrice.compareTo(BigDecimal.ZERO) > 0
                && salePrice.compareTo(price) < 0;
    }

    public Set<String> extractColors() {
        Set<String> colors = new LinkedHashSet<>();
        if (variants != null) {
            for (CatalogVariant v : variants) {
                if (v.getColor() != null && !v.getColor().isBlank()) {
                    colors.add(v.getColor());
                }
            }
        }
        return colors;
    }

    public Set<String> extractSizes() {
        Set<String> sizes = new LinkedHashSet<>();
        if (variants != null) {
            for (CatalogVariant v : variants) {
                if (v.getSize() != null && !v.getSize().isBlank()) {
                    sizes.add(v.getSize());
                }
            }
        }
        return sizes;
    }

    public Map<String, Integer> extractStockMap() {
        Map<String, Integer> stockMap = new LinkedHashMap<>();
        if (variants != null) {
            for (CatalogVariant v : variants) {
                stockMap.put(buildVariantKey(v.getSize(), v.getColor()), v.getQuantity() != null ? v.getQuantity() : 0);
            }
        }
        return stockMap;
    }

    /**
     * Đồng bộ danh sách biến thể từ map tồn kho {@code "Size-Color" -> quantity}
     * mà vẫn giữ lại SKU/ID của các biến thể đã tồn tại.
     */
    public void syncVariantsFromStockMap(Map<String, Integer> stockMap) {
        ensureId();
        if (this.variants == null) {
            this.variants = new LinkedHashSet<>();
        }
        if (stockMap == null || stockMap.isEmpty()) {
            this.variants.clear();
            return;
        }

        Map<String, CatalogVariant> existingByKey = new HashMap<>();
        for (CatalogVariant v : this.variants) {
            existingByKey.put(v.getSize() + "\u0000" + v.getColor(), v);
        }

        Set<String> incomingCompositeKeys = new HashSet<>();
        for (Map.Entry<String, Integer> entry : stockMap.entrySet()) {
            String[] parsed = parseVariantKey(entry.getKey());
            String size = parsed[0];
            String color = parsed[1];
            String compositeKey = size + "\u0000" + color;
            incomingCompositeKeys.add(compositeKey);
            int qty = Math.max(0, entry.getValue() != null ? entry.getValue() : 0);

            CatalogVariant existing = existingByKey.get(compositeKey);
            if (existing != null) {
                existing.setQuantity(qty);
            } else {
                CatalogVariant created = CatalogVariant.builder()
                        .id(UUID.randomUUID().toString())
                        .product(this)
                        .sku(generateSku(this.id, size, color))
                        .size(size)
                        .color(color)
                        .quantity(qty)
                        .lowStockThreshold(5)
                        .build();
                this.variants.add(created);
            }
        }

        this.variants.removeIf(v -> !incomingCompositeKeys.contains(v.getSize() + "\u0000" + v.getColor()));
    }

    public void addOrIncrementVariant(String variantKey, int deltaQuantity) {
        ensureId();
        if (this.variants == null) {
            this.variants = new LinkedHashSet<>();
        }
        String[] parsed = parseVariantKey(variantKey);
        String size = parsed[0];
        String color = parsed[1];
        for (CatalogVariant v : this.variants) {
            if (Objects.equals(v.getSize(), size) && Objects.equals(v.getColor(), color)) {
                int current = v.getQuantity() != null ? v.getQuantity() : 0;
                v.setQuantity(Math.max(0, current + deltaQuantity));
                return;
            }
        }
        this.variants.add(CatalogVariant.builder()
                .id(UUID.randomUUID().toString())
                .product(this)
                .sku(generateSku(this.id, size, color))
                .size(size)
                .color(color)
                .quantity(Math.max(0, deltaQuantity))
                .lowStockThreshold(5)
                .build());
    }

    public static String buildVariantKey(String size, String color) {
        return StockUpdateDto.buildVariantKey(size, color);
    }

    public static String[] parseVariantKey(String variantKey) {
        if (variantKey == null || variantKey.isBlank()) {
            return new String[]{"DEFAULT", ""};
        }
        int sep = variantKey.indexOf('-');
        if (sep < 0) {
            return new String[]{variantKey.trim(), ""};
        }
        String size = variantKey.substring(0, sep).trim();
        String color = variantKey.substring(sep + 1).trim();
        return new String[]{size.isEmpty() ? "DEFAULT" : size, color};
    }

    public static String generateSku(String productId, String size, String color) {
        String prefix = (productId != null && productId.length() >= 8)
                ? productId.substring(0, 8).toUpperCase(Locale.ROOT)
                : UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        String sizePart = sanitizeSkuToken(size);
        String colorPart = sanitizeSkuToken(color);
        String hash = Integer.toHexString(Objects.hash(productId, size, color)).toUpperCase(Locale.ROOT);
        String raw = prefix + "-" + sizePart + (colorPart.isEmpty() ? "" : "-" + colorPart) + "-" + hash;
        return raw.length() > 100 ? raw.substring(0, 100) : raw;
    }

    private static String sanitizeSkuToken(String input) {
        if (input == null || input.isBlank()) {
            return "";
        }
        String normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
                .replace('\u0111', 'd').replace('\u0110', 'D')
                .replaceAll("\\p{M}+", "")
                .toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]+", "");
        return normalized.length() > 20 ? normalized.substring(0, 20) : normalized;
    }
}

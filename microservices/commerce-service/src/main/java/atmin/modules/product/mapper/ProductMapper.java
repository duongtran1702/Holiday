package atmin.modules.product.mapper;

import atmin.modules.product.catalog.document.ProductCatalogDocument;
import atmin.modules.product.dto.CreateProductDto;
import atmin.modules.product.dto.ProductDto;
import atmin.modules.product.dto.SizeChartDto;
import atmin.modules.product.entity.CatalogSizeChart;
import atmin.modules.product.entity.Product;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class ProductMapper {

    public ProductDto toDto(Product product) {
        return toDto(product, null);
    }

    public ProductDto toDto(Product product, List<String> productImages) {
        if (product == null) {
            return null;
        }
        List<String> resolvedImages = normalizeImages(product.getImage(), productImages);
        String coverImage = resolvedImages.isEmpty() ? product.getImage() : resolvedImages.getFirst();
        List<String> categories = resolveTagList(null, product.getCategory());
        List<String> badges = resolveTagList(null, product.getBadge());
        return ProductDto.builder()
                .id(product.getId())
                .name(product.getName())
                .category(joinTagList(categories))
                .categories(categories)
                .price(product.getPrice())
                .salePrice(product.getSalePrice())
                .discountPercent(product.calculateDiscountPercent())
                .rating(product.getRating())
                .reviews(product.getReviews())
                .image(coverImage)
                .images(resolvedImages)
                .badge(joinTagList(badges))
                .badges(badges)
                .status(product.getStatus())
                .availableFrom(product.getAvailableFrom())
                .colors(product.extractColors())
                .sizes(product.extractSizes())
                .stock(product.extractStockMap())
                .build();
    }

    public ProductDto toDto(ProductCatalogDocument doc) {
        if (doc == null) {
            return null;
        }
        List<String> resolvedImages = normalizeImages(doc.getImage(), doc.getImages());
        String coverImage = resolvedImages.isEmpty() ? doc.getImage() : resolvedImages.getFirst();
        List<String> categories = resolveTagList(doc.getCategories(), doc.getCategory());
        List<String> badges = resolveTagList(doc.getBadges(), doc.getBadge());
        return ProductDto.builder()
                .id(doc.getId())
                .name(doc.getName())
                .category(joinTagList(categories))
                .categories(categories)
                .price(doc.getPrice())
                .salePrice(doc.getSalePrice())
                .discountPercent(Product.calculateDiscountPercent(doc.getPrice(), doc.getSalePrice()))
                .rating(doc.getRating())
                .reviews(doc.getReviews())
                .image(coverImage)
                .images(resolvedImages)
                .badge(joinTagList(badges))
                .badges(badges)
                .status(doc.getStatus())
                .availableFrom(doc.getAvailableFrom())
                .colors(doc.getColors() != null ? doc.getColors() : Set.of())
                .sizes(doc.getSizes() != null ? doc.getSizes() : Set.of())
                .stock(doc.getStock() != null ? doc.getStock() : Map.of())
                .build();
    }

    public atmin.modules.product.api.ProductDto toInternalDto(Product product) {
        if (product == null) {
            return null;
        }
        List<String> categories = resolveTagList(null, product.getCategory());
        List<String> badges = resolveTagList(null, product.getBadge());
        return atmin.modules.product.api.ProductDto.builder()
                .id(product.getId())
                .name(product.getName())
                .category(joinTagList(categories))
                .categories(categories)
                .price(product.getPrice())
                .salePrice(product.getSalePrice())
                .rating(product.getRating())
                .reviews(product.getReviews())
                .image(product.getImage())
                .badge(joinTagList(badges))
                .badges(badges)
                .status(product.getStatus())
                .colors(product.extractColors())
                .sizes(product.extractSizes())
                .stock(product.extractStockMap())
                .build();
    }

    public ProductCatalogDocument toCatalogDocument(Product product) {
        return toCatalogDocument(product, null);
    }

    public ProductCatalogDocument toCatalogDocument(Product product, List<String> productImages) {
        List<String> resolvedImages = normalizeImages(product.getImage(), productImages);
        String coverImage = resolvedImages.isEmpty() ? product.getImage() : resolvedImages.getFirst();
        List<String> categories = resolveTagList(null, product.getCategory());
        List<String> badges = resolveTagList(null, product.getBadge());
        return ProductCatalogDocument.builder()
                .id(product.getId())
                .name(product.getName())
                .category(joinTagList(categories))
                .categories(categories)
                .price(product.getPrice())
                .salePrice(product.getSalePrice())
                .rating(product.getRating())
                .reviews(product.getReviews())
                .image(coverImage)
                .images(resolvedImages)
                .badge(joinTagList(badges))
                .badges(badges)
                .status(product.getStatus())
                .availableFrom(product.getAvailableFrom())
                .colors(product.extractColors())
                .sizes(product.extractSizes())
                .stock(product.extractStockMap())
                .createdAt(product.getCreatedAt())
                .updatedAt(product.getUpdatedAt())
                .build();
    }

    public SizeChartDto toSizeChartDto(CatalogSizeChart entity) {
        return SizeChartDto.builder()
                .id(entity.getId())
                .size(entity.getSize())
                .chestMin(entity.getChestMin())
                .chestMax(entity.getChestMax())
                .waistMin(entity.getWaistMin())
                .waistMax(entity.getWaistMax())
                .hipMin(entity.getHipMin())
                .hipMax(entity.getHipMax())
                .heightMin(entity.getHeightMin())
                .heightMax(entity.getHeightMax())
                .weightMin(entity.getWeightMin())
                .weightMax(entity.getWeightMax())
                .build();
    }

    public void applyCreateDto(CreateProductDto dto, Product product) {
        product.setName(dto.getName());
        List<String> categories = resolveTagList(dto.getCategories(), dto.getCategory());
        product.setCategory(joinTagList(categories));
        product.setPrice(dto.getPrice());
        if (dto.getSalePrice() != null) {
            if (dto.getSalePrice().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Giá sale phải lớn hơn 0");
            }
            if (dto.getPrice() == null || dto.getSalePrice().compareTo(dto.getPrice()) >= 0) {
                throw new IllegalArgumentException("Giá sale phải nhỏ hơn giá gốc");
            }
        }
        product.setSalePrice(dto.getSalePrice());
        product.setMaterial(null);
        product.setRating(dto.getRating() != null ? dto.getRating() : 0.0);
        product.setReviews(dto.getReviews() != null ? dto.getReviews() : 0);
        List<String> normalizedImages = normalizeImages(dto.getImage(), dto.getImages());
        product.setImage(normalizedImages.isEmpty() ? null : normalizedImages.getFirst());
        List<String> badges = resolveTagList(dto.getBadges(), dto.getBadge());
        product.setBadge(joinTagList(badges));
        product.setStatus(dto.getStatus() != null ? dto.getStatus() : "ACTIVE");
        product.setAvailableFrom(dto.getAvailableFrom());

        Map<String, Integer> stockMap = dto.getStock();
        if ((stockMap == null || stockMap.isEmpty()) && dto.getSizes() != null && !dto.getSizes().isEmpty()) {
            Map<String, Integer> generated = new LinkedHashMap<>();
            boolean hasColors = dto.getColors() != null && !dto.getColors().isEmpty();
            for (String s : dto.getSizes()) {
                if (hasColors) {
                    for (String c : dto.getColors()) {
                        generated.put(Product.buildVariantKey(s, c), 0);
                    }
                } else {
                    generated.put(Product.buildVariantKey(s, null), 0);
                }
            }
            stockMap = generated;
        }
        product.syncVariantsFromStockMap(stockMap);
    }

    public static List<String> resolveTagList(List<String> list, String commaSeparated) {
        Set<String> unique = new LinkedHashSet<>();
        if (list != null && !list.isEmpty()) {
            for (String item : list) {
                appendTokens(unique, item);
            }
        } else {
            appendTokens(unique, commaSeparated);
        }
        return new ArrayList<>(unique);
    }

    public static String joinTagList(List<String> tags) {
        return (tags == null || tags.isEmpty()) ? null : String.join(", ", tags);
    }

    private static void appendTokens(Set<String> target, String raw) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                target.add(trimmed);
            }
        }
    }

    public static List<String> normalizeImages(String primaryImage, List<String> extraImages) {
        Set<String> unique = new LinkedHashSet<>();
        if (extraImages != null) {
            for (String url : extraImages) {
                if (url != null && !url.isBlank()) {
                    unique.add(url.trim());
                }
            }
        }
        if (primaryImage != null && !primaryImage.isBlank()) {
            String trimmed = primaryImage.trim();
            if (!unique.contains(trimmed)) {
                List<String> ordered = new ArrayList<>();
                ordered.add(trimmed);
                ordered.addAll(unique);
                return ordered;
            }
        }
        return new ArrayList<>(unique);
    }
}

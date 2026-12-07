package atmin.modules.product.mapper;

import atmin.modules.product.catalog.document.ProductCatalogDocument;
import atmin.modules.product.dto.CreateProductDto;
import atmin.modules.product.dto.ProductDto;
import atmin.modules.product.entity.Product;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@Component
public class ProductMapper {

    public ProductDto toDto(Product product) {
        if (product == null) {
            return null;
        }
        return ProductDto.builder()
                .id(product.getId())
                .name(product.getName())
                .category(product.getCategory())
                .price(product.getPrice())
                .material(product.getMaterial())
                .rating(product.getRating())
                .reviews(product.getReviews())
                .image(product.getImage())
                .badge(product.getBadge())
                .status(product.getStatus())
                .colors(copySet(product.getColors()))
                .sizes(copySet(product.getSizes()))
                .stock(copyMap(product.getStock()))
                .build();
    }

    public ProductDto toDto(ProductCatalogDocument doc) {
        if (doc == null) {
            return null;
        }
        return ProductDto.builder()
                .id(doc.getId())
                .name(doc.getName())
                .category(doc.getCategory())
                .price(doc.getPrice())
                .material(doc.getMaterial())
                .rating(doc.getRating())
                .reviews(doc.getReviews())
                .image(doc.getImage())
                .badge(doc.getBadge())
                .status(doc.getStatus())
                .colors(doc.getColors() != null ? doc.getColors() : Set.of())
                .sizes(doc.getSizes() != null ? doc.getSizes() : Set.of())
                .stock(doc.getStock() != null ? doc.getStock() : Map.of())
                .build();
    }

    public atmin.modules.product.api.ProductDto toInternalDto(Product product) {
        if (product == null) {
            return null;
        }
        return atmin.modules.product.api.ProductDto.builder()
                .id(product.getId())
                .name(product.getName())
                .category(product.getCategory())
                .price(product.getPrice())
                .material(product.getMaterial())
                .rating(product.getRating())
                .reviews(product.getReviews())
                .image(product.getImage())
                .badge(product.getBadge())
                .status(product.getStatus())
                .colors(copySet(product.getColors()))
                .sizes(copySet(product.getSizes()))
                .stock(copyMap(product.getStock()))
                .build();
    }

    public ProductCatalogDocument toCatalogDocument(Product product) {
        return ProductCatalogDocument.builder()
                .id(product.getId())
                .name(product.getName())
                .category(product.getCategory())
                .price(product.getPrice())
                .material(product.getMaterial())
                .rating(product.getRating())
                .reviews(product.getReviews())
                .image(product.getImage())
                .badge(product.getBadge())
                .status(product.getStatus())
                .colors(copySet(product.getColors()))
                .sizes(copySet(product.getSizes()))
                .stock(copyMap(product.getStock()))
                .createdAt(product.getCreatedAt())
                .updatedAt(product.getUpdatedAt())
                .build();
    }

    public void applyCreateDto(CreateProductDto dto, Product product) {
        product.setName(dto.getName());
        product.setCategory(dto.getCategory());
        product.setPrice(dto.getPrice());
        product.setMaterial(dto.getMaterial());
        product.setRating(dto.getRating() != null ? dto.getRating() : 0.0);
        product.setReviews(dto.getReviews() != null ? dto.getReviews() : 0);
        product.setImage(dto.getImage());
        product.setBadge(dto.getBadge());
        product.setStatus(dto.getStatus() != null ? dto.getStatus() : "ACTIVE");
        product.setColors(dto.getColors());
        product.setSizes(dto.getSizes());
        product.setStock(dto.getStock());
    }

    private Set<String> copySet(Set<String> source) {
        return source != null ? new HashSet<>(source) : Set.of();
    }

    private Map<String, Integer> copyMap(Map<String, Integer> source) {
        return source != null ? new HashMap<>(source) : Map.of();
    }
}

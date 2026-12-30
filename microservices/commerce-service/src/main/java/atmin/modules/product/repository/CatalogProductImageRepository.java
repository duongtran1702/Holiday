package atmin.modules.product.repository;

import atmin.modules.product.entity.CatalogProductImage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface CatalogProductImageRepository extends JpaRepository<CatalogProductImage, String> {
    List<CatalogProductImage> findByProductIdOrderBySortOrderAsc(String productId);
    List<CatalogProductImage> findByProductIdInOrderBySortOrderAsc(Collection<String> productIds);
    void deleteByProductId(String productId);
}

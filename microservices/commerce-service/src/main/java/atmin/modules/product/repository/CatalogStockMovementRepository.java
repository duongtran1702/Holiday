package atmin.modules.product.repository;

import atmin.modules.product.entity.CatalogStockMovement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface CatalogStockMovementRepository extends JpaRepository<CatalogStockMovement, String> {
    Page<CatalogStockMovement> findAllByOrderByCreatedAtDesc(Pageable pageable);
    Page<CatalogStockMovement> findByVariantIdOrderByCreatedAtDesc(String variantId, Pageable pageable);
    boolean existsByReasonAndRefTypeAndRefIdAndVariantId(String reason, String refType, String refId, String variantId);
}

package atmin.modules.product.repository;

import atmin.modules.product.entity.CatalogVariant;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CatalogVariantRepository extends JpaRepository<CatalogVariant, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM CatalogVariant v JOIN FETCH v.product WHERE v.id = :id")
    Optional<CatalogVariant> findByIdForUpdate(@Param("id") String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM CatalogVariant v JOIN FETCH v.product p " +
            "WHERE v.product.id = :productId AND v.size = :size AND v.color = :color AND p.deletedAt IS NULL")
    Optional<CatalogVariant> findVariantForUpdate(
            @Param("productId") String productId,
            @Param("size") String size,
            @Param("color") String color);

    @Query("SELECT v FROM CatalogVariant v JOIN FETCH v.product p " +
            "WHERE p.deletedAt IS NULL AND v.quantity <= v.lowStockThreshold " +
            "ORDER BY v.quantity ASC, p.name ASC")
    List<CatalogVariant> findLowStockVariants();
}

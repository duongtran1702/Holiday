package atmin.modules.product.repository;

import atmin.modules.product.entity.Product;
import org.jspecify.annotations.NullMarked;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, String>, JpaSpecificationExecutor<Product> {

    @Override
    @NullMarked
    @EntityGraph(attributePaths = {"variants"})
    List<Product> findAll();

    @Override
    @NullMarked
    @EntityGraph(attributePaths = {"variants"})
    List<Product> findAll(Sort sort);

    @Override
    @NullMarked
    @EntityGraph(attributePaths = {"variants"})
    Optional<Product> findById(String id);

    @EntityGraph(attributePaths = {"variants"})
    List<Product> findByIdIn(List<String> ids);

    @Modifying
    @Query(value = "UPDATE catalog_variants SET quantity = quantity - :qty " +
            "WHERE product_id = :productId " +
            "AND (CASE WHEN color = '' THEN size ELSE CONCAT(size, '-', color) END) = :variant " +
            "AND quantity >= :qty", nativeQuery = true)
    int decrementStockAtomic(@Param("productId") String productId,
                             @Param("variant") String variant,
                             @Param("qty") int qty);

    @Modifying
    @Query(value = "UPDATE catalog_variants SET quantity = quantity + :qty " +
            "WHERE product_id = :productId " +
            "AND (CASE WHEN color = '' THEN size ELSE CONCAT(size, '-', color) END) = :variant", nativeQuery = true)
    int incrementStockAtomic(@Param("productId") String productId,
                             @Param("variant") String variant,
                             @Param("qty") int qty);
}

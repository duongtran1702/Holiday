package atmin.modules.product.repository;

import atmin.modules.product.entity.Product;
import org.jspecify.annotations.NullMarked;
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
    @EntityGraph(attributePaths = {"colors", "sizes", "stock"})
    List<Product> findAll();

    @Override
    @NullMarked
    @EntityGraph(attributePaths = {"colors", "sizes", "stock"})
    Optional<Product> findById(String id);

    @EntityGraph(attributePaths = {"colors", "sizes", "stock"})
    List<Product> findByIdIn(List<String> ids);

    @Query("SELECT DISTINCT c FROM Product p JOIN p.colors c")
    List<String> findAllDistinctColors();

    @Modifying
    @Query(value = "UPDATE product_stocks SET quantity = quantity - :qty " +
            "WHERE product_id = :productId AND variant = :variant AND quantity >= :qty", nativeQuery = true)
    int decrementStockAtomic(@Param("productId") String productId,
                             @Param("variant") String variant,
                             @Param("qty") int qty);

    @Modifying
    @Query(value = "UPDATE product_stocks SET quantity = quantity + :qty " +
            "WHERE product_id = :productId AND variant = :variant", nativeQuery = true)
    int incrementStockAtomic(@Param("productId") String productId,
                             @Param("variant") String variant,
                             @Param("qty") int qty);
}

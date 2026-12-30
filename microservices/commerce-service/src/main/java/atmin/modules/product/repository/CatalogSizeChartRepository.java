package atmin.modules.product.repository;

import atmin.modules.product.entity.CatalogSizeChart;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CatalogSizeChartRepository extends JpaRepository<CatalogSizeChart, String> {
    List<CatalogSizeChart> findByProductIdOrderBySizeAsc(String productId);
    void deleteByProductId(String productId);
}

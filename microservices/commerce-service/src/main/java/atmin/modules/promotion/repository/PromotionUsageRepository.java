package atmin.modules.promotion.repository;

import atmin.modules.promotion.entity.PromotionUsage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface PromotionUsageRepository extends JpaRepository<PromotionUsage, String> {
    long countByPromotionIdAndUserId(String promotionId, String userId);
    List<PromotionUsage> findByOrderId(String orderId);
    void deleteByOrderId(String orderId);

    @Query("""
            SELECT u.promotionId, COUNT(u) FROM PromotionUsage u
            WHERE u.userId = :userId AND u.promotionId IN :promotionIds
            GROUP BY u.promotionId
            """)
    List<Object[]> countUsageByUserAndPromotionIds(
            @Param("userId") String userId,
            @Param("promotionIds") Collection<String> promotionIds);
}

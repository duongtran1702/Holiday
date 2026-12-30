package atmin.modules.promotion.repository;

import atmin.modules.promotion.entity.Promotion;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface PromotionRepository extends JpaRepository<Promotion, String> {
    Optional<Promotion> findByCodeAndDeletedAtIsNull(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Promotion p WHERE p.code = :code AND p.deletedAt IS NULL")
    Optional<Promotion> findByCodeForUpdate(@Param("code") String code);

    @Query("""
            SELECT p FROM Promotion p
            WHERE p.status = 'ACTIVE'
              AND p.deletedAt IS NULL
              AND p.targetType IN :targetTypes
              AND (p.startDate IS NULL OR p.startDate <= :now)
              AND (p.expiryDate IS NULL OR p.expiryDate > :now)
              AND (p.usageLimit IS NULL OR p.usedCount < p.usageLimit)
            ORDER BY p.createdAt DESC
            """)
    List<Promotion> findActivePublicPromotions(
            @Param("targetTypes") Collection<String> targetTypes,
            @Param("now") LocalDateTime now);
}

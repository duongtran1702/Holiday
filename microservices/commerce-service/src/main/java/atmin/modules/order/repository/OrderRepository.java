package atmin.modules.order.repository;

import atmin.modules.order.entity.EmailStatus;
import atmin.modules.order.entity.Order;
import atmin.modules.order.entity.OrderStatus;
import atmin.modules.payment.entity.PaymentMethod;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderRepository extends JpaRepository<Order, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.orderCode = :orderCode")
    Optional<Order> findByOrderCodeForUpdate(@Param("orderCode") Long orderCode);

    Optional<Order> findByOrderCode(Long orderCode);

    Optional<Order> findByIdempotencyKeyAndUserId(String idempotencyKey, String userId);

    @Query("SELECT COUNT(o) FROM Order o WHERE o.status = :status AND o.createdAt >= :startDate")
    long countByStatusAndCreatedAtAfter(@Param("status") OrderStatus status, @Param("startDate") LocalDateTime startDate);

    @Query("SELECT o.status, COUNT(o) FROM Order o GROUP BY o.status")
    List<Object[]> countOrdersByStatus();

    List<Order> findAll(Sort sort);

    List<Order> findByEmailStatus(EmailStatus emailStatus);

    List<Order> findByUserIdOrderByCreatedAtDesc(String userId);

    List<Order> findByCreatedAtBetween(LocalDateTime startDate, LocalDateTime endDate);

    List<Order> findByCreatedAtGreaterThanEqual(LocalDateTime startDate);

    @Query("SELECT o.userId, COUNT(o) FROM Order o WHERE o.userId IN :userIds GROUP BY o.userId")
    List<Object[]> countOrdersByUserIds(@Param("userIds") List<String> userIds);

    @Query("SELECT o.id FROM Order o WHERE o.paymentMethod = :method AND o.status = :status " +
            "AND o.paymentStatus = 'UNPAID' AND o.paymentExpiresAt IS NOT NULL AND o.paymentExpiresAt <= :now")
    List<String> findExpiredUnpaidOrderIds(@Param("method") PaymentMethod method,
                                           @Param("status") OrderStatus status,
                                           @Param("now") LocalDateTime now);

    @Query("SELECT o.id FROM Order o WHERE o.status = :status AND o.deliveredAt IS NOT NULL AND o.deliveredAt <= :cutoff")
    List<String> findDeliveredOrderIdsBefore(@Param("status") OrderStatus status,
                                             @Param("cutoff") LocalDateTime cutoff);
}

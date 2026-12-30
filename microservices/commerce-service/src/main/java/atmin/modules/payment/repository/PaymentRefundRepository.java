package atmin.modules.payment.repository;

import atmin.modules.payment.entity.PaymentRefund;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PaymentRefundRepository extends JpaRepository<PaymentRefund, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM PaymentRefund r WHERE r.id = :id")
    Optional<PaymentRefund> findByIdForUpdate(@Param("id") String id);

    boolean existsByReturnRequestId(String returnRequestId);

    boolean existsByOrderIdAndStatus(String orderId, String status);

    Page<PaymentRefund> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<PaymentRefund> findByStatusOrderByCreatedAtDesc(String status, Pageable pageable);
}

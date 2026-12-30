package atmin.modules.returns.repository;

import atmin.modules.returns.entity.ReturnRequest;
import atmin.modules.returns.entity.ReturnStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

@Repository
public interface ReturnRequestRepository extends JpaRepository<ReturnRequest, String> {
    Page<ReturnRequest> findByUserIdOrderByCreatedAtDesc(String userId, Pageable pageable);
    Page<ReturnRequest> findAllByOrderByCreatedAtDesc(Pageable pageable);
    List<ReturnRequest> findByOrderIdInAndStatusIn(Collection<String> orderIds, Collection<ReturnStatus> statuses);
    long countByStatusIn(Collection<ReturnStatus> statuses);

    @Query("SELECT COALESCE(SUM(r.refundAmount), 0) FROM ReturnRequest r WHERE r.status = :status")
    BigDecimal sumRefundAmountByStatus(@Param("status") ReturnStatus status);
}

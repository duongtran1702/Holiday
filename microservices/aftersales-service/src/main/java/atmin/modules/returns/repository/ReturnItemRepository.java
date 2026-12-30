package atmin.modules.returns.repository;

import atmin.modules.returns.entity.ReturnItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface ReturnItemRepository extends JpaRepository<ReturnItem, String> {
    List<ReturnItem> findByReturnRequestId(String returnRequestId);

    List<ReturnItem> findByReturnRequestIdIn(List<String> returnRequestIds);

    @Query("""
            SELECT ri.selectedSize, rr.reasonCode, SUM(ri.quantity)
            FROM ReturnItem ri JOIN ReturnRequest rr ON ri.returnRequestId = rr.id
            WHERE ri.productId = :productId AND rr.createdAt >= :since
              AND rr.status IN ('REQUESTED', 'APPROVED', 'RECEIVED', 'REFUNDED')
            GROUP BY ri.selectedSize, rr.reasonCode
            """)
    List<Object[]> aggregateStatsByProductSince(@Param("productId") String productId, @Param("since") LocalDateTime since);
}

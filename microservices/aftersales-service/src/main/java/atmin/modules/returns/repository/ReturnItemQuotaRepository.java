package atmin.modules.returns.repository;

import atmin.modules.returns.entity.ReturnItemQuota;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ReturnItemQuotaRepository extends JpaRepository<ReturnItemQuota, String> {

    @Modifying
    @Query("""
            UPDATE ReturnItemQuota q
            SET q.returnedQuantity = q.returnedQuantity + :qty
            WHERE q.orderItemId = :orderItemId AND (q.returnedQuantity + :qty) <= q.purchasedQuantity
            """)
    int tryReserveReturnQuota(@Param("orderItemId") String orderItemId, @Param("qty") int qty);

    @Modifying
    @Query("""
            UPDATE ReturnItemQuota q
            SET q.returnedQuantity = CASE WHEN q.returnedQuantity >= :qty THEN q.returnedQuantity - :qty ELSE 0 END
            WHERE q.orderItemId = :orderItemId
            """)
    int releaseReturnQuota(@Param("orderItemId") String orderItemId, @Param("qty") int qty);
}

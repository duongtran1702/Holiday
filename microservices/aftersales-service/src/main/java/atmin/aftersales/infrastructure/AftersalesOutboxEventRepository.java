package atmin.aftersales.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AftersalesOutboxEventRepository extends JpaRepository<AftersalesOutboxEvent, String> {

    @Query(value = "SELECT * FROM outbox_events WHERE status = 'PENDING' ORDER BY created_at ASC LIMIT :limit FOR UPDATE SKIP LOCKED", nativeQuery = true)
    List<AftersalesOutboxEvent> findPendingBatchForUpdate(@Param("limit") int limit);
}

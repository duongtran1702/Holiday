package atmin.modules.promotion.repository;

import atmin.modules.promotion.entity.ProcessedEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ProcessedEventRepository extends JpaRepository<ProcessedEvent, String> {

    @Modifying
    @Query(value = "INSERT IGNORE INTO processed_events (event_key, processed_at) VALUES (:eventKey, NOW())", nativeQuery = true)
    int insertIgnore(@Param("eventKey") String eventKey);

    default boolean tryAcquire(String eventKey) {
        return insertIgnore(eventKey) > 0;
    }
}

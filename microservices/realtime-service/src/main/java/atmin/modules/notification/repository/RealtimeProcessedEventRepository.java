package atmin.modules.notification.repository;

import atmin.modules.notification.entity.RealtimeProcessedEvent;
import org.springframework.data.mongodb.repository.MongoRepository;

public interface RealtimeProcessedEventRepository extends MongoRepository<RealtimeProcessedEvent, String> {
    boolean existsByEventId(String eventId);
}

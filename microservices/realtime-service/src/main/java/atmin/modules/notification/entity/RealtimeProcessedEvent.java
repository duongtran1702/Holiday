package atmin.modules.notification.entity;

import lombok.*;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Document(collection = "processed_events")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RealtimeProcessedEvent {

    @Id
    private String id;

    @Indexed(name = "idx_processed_events_event_id", unique = true)
    private String eventId;

    @CreatedDate
    @Indexed(name = "idx_processed_events_ttl", expireAfter = "7d")
    private LocalDateTime processedAt;
}

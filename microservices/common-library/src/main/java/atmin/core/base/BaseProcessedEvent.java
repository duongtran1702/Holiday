package atmin.core.base;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@MappedSuperclass
public abstract class BaseProcessedEvent {

    @Id
    @Column(name = "event_key", length = 150, nullable = false, updatable = false)
    private String eventKey;

    @CreationTimestamp
    @Column(name = "processed_at", nullable = false, updatable = false)
    private LocalDateTime processedAt;

    protected BaseProcessedEvent(String eventKey) {
        this.eventKey = eventKey;
    }
}

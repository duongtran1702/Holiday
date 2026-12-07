package atmin.modules.promotion.entity;

import atmin.core.base.BaseProcessedEvent;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "processed_events")
@NoArgsConstructor
public class ProcessedEvent extends BaseProcessedEvent {

    public ProcessedEvent(String eventKey) {
        super(eventKey);
    }
}

package atmin.commerce.infrastructure;

import atmin.common.event.CommerceEvents;
import atmin.common.event.CommerceEvents.AuditRecordedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class OutboxService {

    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    @Transactional
    public void recordEvent(String aggregateType, String aggregateId, String eventType, String topic, Object payload) {
        try {
            String jsonPayload = objectMapper.writeValueAsString(payload);
            saveOutbox(aggregateType, aggregateId, eventType, topic, jsonPayload);
        } catch (JacksonException e) {
            log.error("[Transactional Outbox] Lỗi serialize JSON payload cho aggregateId {}: {}", aggregateId, e.getMessage());
            throw new IllegalStateException("Lỗi ghi nhận Transactional Outbox Event", e);
        }
    }

    @Transactional
    public void recordCommerceEvent(String aggregateType, String aggregateId, String eventType, Object payload) {
        try {
            Map<String, Object> envelope = new LinkedHashMap<>();
            envelope.put("eventId", UUID.randomUUID().toString());
            envelope.put("eventType", eventType);
            envelope.put("aggregateType", aggregateType);
            envelope.put("aggregateId", aggregateId);
            envelope.put("occurredAt", LocalDateTime.now().toString());
            envelope.put("data", payload);
            String jsonPayload = objectMapper.writeValueAsString(envelope);
            saveOutbox(aggregateType, aggregateId, eventType, CommerceEvents.TOPIC_COMMERCE_EVENTS, jsonPayload);
        } catch (JacksonException e) {
            log.error("[Transactional Outbox] Lỗi serialize commerce envelope cho {}: {}", aggregateId, e.getMessage());
            throw new IllegalStateException("Lỗi ghi nhận Transactional Outbox Event", e);
        }
    }

    @Transactional
    public void recordAuditEvent(String actorId, String action, String entityType, String entityId, String summary) {
        AuditRecordedEvent audit = new AuditRecordedEvent(
                UUID.randomUUID().toString(),
                "commerce-service",
                actorId,
                action,
                entityType,
                entityId,
                summary,
                null
        );
        recordEvent(entityType, entityId, "AUDIT_RECORDED", CommerceEvents.TOPIC_AUDIT_EVENTS, audit);
    }

    private void saveOutbox(String aggregateType, String aggregateId, String eventType, String topic, String jsonPayload) {
        OutboxEvent event = OutboxEvent.builder()
                .aggregateType(aggregateType)
                .aggregateId(aggregateId)
                .eventType(eventType)
                .topic(topic)
                .payload(jsonPayload)
                .status(OutboxStatus.PENDING)
                .build();
        outboxEventRepository.save(event);
    }
}

package atmin.aftersales.infrastructure;

import atmin.common.event.AftersalesEvents;
import atmin.common.event.CommerceEvents;
import atmin.common.event.CommerceEvents.AuditRecordedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
@Slf4j
public class AftersalesOutboxPublisher {

    private static final int BATCH_SIZE = 50;
    private static final int MAX_RETRIES = 5;
    private static final long SEND_TIMEOUT_SECONDS = 5L;

    private final AftersalesOutboxEventRepository outboxRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public void recordEvent(String topic, String aggregateId, String eventType, Object eventPayload) {
        AftersalesOutboxEvent outbox = AftersalesOutboxEvent.builder()
                .topic(topic)
                .aggregateId(aggregateId)
                .eventType(eventType)
                .payload(objectMapper.writeValueAsString(eventPayload))
                .status("PENDING")
                .build();
        outboxRepository.save(outbox);
    }

    public void recordAftersalesEvent(String aggregateId, String eventType, Object eventPayload) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", UUID.randomUUID().toString());
        envelope.put("eventType", eventType);
        envelope.put("aggregateType", "RETURN_REQUEST");
        envelope.put("aggregateId", aggregateId);
        envelope.put("occurredAt", LocalDateTime.now().toString());
        envelope.put("data", eventPayload);
        recordEvent(AftersalesEvents.TOPIC_AFTERSALES_EVENTS, aggregateId, eventType, envelope);
    }

    public void recordAuditEvent(String actorId, String action, String entityType, String entityId, String summary) {
        AuditRecordedEvent audit = new AuditRecordedEvent(
                UUID.randomUUID().toString(),
                "aftersales-service",
                actorId,
                action,
                entityType,
                entityId,
                summary,
                null
        );
        recordEvent(CommerceEvents.TOPIC_AUDIT_EVENTS, entityId, "AUDIT_RECORDED", audit);
    }

    @Scheduled(fixedDelay = 2000)
    @Transactional
    public void publishPendingEvents() {
        List<AftersalesOutboxEvent> pending = outboxRepository.findPendingBatchForUpdate(BATCH_SIZE);
        if (pending.isEmpty()) {
            return;
        }
        for (AftersalesOutboxEvent ev : pending) {
            try {
                // Parse JSON string -> Map so JacksonJsonSerializer does not double-quote JSON payloads
                Object wirePayload = objectMapper.readValue(ev.getPayload(), Object.class);
                kafkaTemplate.send(ev.getTopic(), ev.getAggregateId(), wirePayload)
                        .get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                ev.setStatus("PUBLISHED");
                ev.setPublishedAt(LocalDateTime.now());
            } catch (Exception ex) {
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                ev.setRetryCount(ev.getRetryCount() + 1);
                if (ev.getRetryCount() >= MAX_RETRIES) {
                    ev.setStatus("FAILED");
                }
                log.warn("[Aftersales Outbox] Lỗi gửi event {}: {}", ev.getId(), ex.getMessage());
            }
        }
        outboxRepository.saveAll(pending);
    }
}

package atmin.commerce.infrastructure;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
@Slf4j
public class OutboxEventPublisher {

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final ObjectMapper objectMapper;

    private static final int BATCH_SIZE = 50;
    private static final int MAX_RETRIES = 5;
    private static final long SEND_TIMEOUT_SECONDS = 5L;

    @Scheduled(fixedDelay = 2000)
    @Transactional
    public void publishPendingEvents() {
        List<OutboxEvent> pendingEvents = outboxEventRepository.findPendingBatchForUpdate(BATCH_SIZE);
        if (pendingEvents.isEmpty()) {
            return;
        }

        for (OutboxEvent event : pendingEvents) {
            try {
                Object wirePayload = objectMapper.readValue(event.getPayload(), Object.class);
                kafkaTemplate.send(event.getTopic(), event.getAggregateId(), wirePayload)
                        .get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                event.setStatus(OutboxStatus.PUBLISHED);
                event.setProcessedAt(LocalDateTime.now());
            } catch (Exception ex) {
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                event.setRetryCount(event.getRetryCount() + 1);
                String msg = ex.getMessage();
                event.setErrorMessage(msg != null && msg.length() > 500 ? msg.substring(0, 500) : msg);
                if (event.getRetryCount() >= MAX_RETRIES) {
                    event.setStatus(OutboxStatus.FAILED);
                    log.error("[Transactional Outbox] Event {} vượt quá số lần thử ({}). Đánh dấu FAILED", event.getId(), MAX_RETRIES, ex);
                } else {
                    log.warn("[Transactional Outbox] Lỗi gửi event {} (lần thử {}): {}", event.getId(), event.getRetryCount(), ex.getMessage());
                }
            }
        }
        outboxEventRepository.saveAll(pendingEvents);
    }
}

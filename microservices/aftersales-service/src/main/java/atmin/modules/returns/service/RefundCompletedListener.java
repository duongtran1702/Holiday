package atmin.modules.returns.service;

import atmin.aftersales.infrastructure.ProcessedEventRepository;
import atmin.common.event.AftersalesEvents.RefundCompletedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.BackOff;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.DltStrategy;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@Slf4j
public class RefundCompletedListener {

    private final ReturnService returnService;
    private final ProcessedEventRepository processedEventRepository;
    private final ObjectMapper objectMapper;

    @RetryableTopic(
            attempts = "3",
            backOff = @BackOff(delay = 1000, multiplier = 2.0),
            dltStrategy = DltStrategy.FAIL_ON_ERROR
    )
    @KafkaListener(
            topics = {"commerce.events", "payment-refund-completed-topic"},
            groupId = "aftersales-service-group"
    )
    @Transactional
    public void handleRefundCompleted(String rawPayload) {
        JsonNode root = objectMapper.readTree(rawPayload);
        if (root.hasNonNull("eventType")
                && !"REFUND_COMPLETED".equalsIgnoreCase(root.get("eventType").asString())) {
            return;
        }
        JsonNode eventNode = root.has("data") ? root.get("data")
                : (root.has("payload") ? root.get("payload") : root);
        RefundCompletedEvent event = objectMapper.treeToValue(eventNode, RefundCompletedEvent.class);

        if (event == null || event.returnRequestId() == null || event.returnRequestId().isBlank()) {
            return;
        }
        if (!processedEventRepository.tryAcquire("refund-completed:" + event.returnRequestId())) {
            return;
        }
        returnService.markRefundedFromEvent(event.returnRequestId());
    }

    @DltHandler
    public void handleDlt(String rawPayload, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        log.error("[DLT] Xử lý RefundCompletedEvent thất bại từ topic {}: {}", topic, rawPayload);
    }
}

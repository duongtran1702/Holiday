package atmin.commerce.saga;

import atmin.commerce.infrastructure.ProcessedEventRepository;
import atmin.common.event.AftersalesEvents.ReturnReceivedEvent;
import atmin.common.event.AftersalesEvents.ReturnedLineItem;
import atmin.modules.payment.api.PaymentInternalApi;
import atmin.modules.product.api.ProductInternalApi;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.BackOff;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.DltStrategy;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;

@Component
@RequiredArgsConstructor
@Slf4j
public class AftersalesEventListener {

    private final ProductInternalApi productInternalApi;
    private final PaymentInternalApi paymentInternalApi;
    private final ProcessedEventRepository processedEventRepository;
    private final ObjectMapper objectMapper;

    @RetryableTopic(
            attempts = "3",
            backOff = @BackOff(delay = 1000, multiplier = 2.0),
            dltStrategy = DltStrategy.FAIL_ON_ERROR
    )
    @KafkaListener(
            topics = {"aftersales.events", "aftersales-return-received-topic"},
            groupId = "commerce-service-group"
    )
    @Transactional
    public void handleReturnReceived(Object payload) {
        Object unwrapped = payload;
        if (unwrapped instanceof ConsumerRecord<?, ?> rec) {
            unwrapped = rec.value();
        } else if (unwrapped instanceof Message<?> msg) {
            unwrapped = msg.getPayload();
        }
        JsonNode root = unwrapped instanceof String s
                ? objectMapper.readTree(s)
                : objectMapper.valueToTree(unwrapped);
        if (root.hasNonNull("eventType") && !"RETURN_RECEIVED".equalsIgnoreCase(root.get("eventType").asString())) {
            return;
        }
        JsonNode eventNode = root.has("data") ? root.get("data")
                : (root.has("payload") ? root.get("payload") : root);
        ReturnReceivedEvent event = objectMapper.treeToValue(eventNode, ReturnReceivedEvent.class);
        if (event == null || event.returnRequestId() == null) {
            return;
        }

        if (!processedEventRepository.tryAcquire("return-received:" + event.returnRequestId())) {
            log.info("Bỏ qua ReturnReceivedEvent trùng lặp cho returnRequestId {}", event.returnRequestId());
            return;
        }

        log.info("Nhận ReturnReceivedEvent cho đơn {}, yêu cầu {}", event.orderId(), event.returnRequestId());
        if (event.items() != null) {
            for (ReturnedLineItem item : event.items()) {
                if ("RESELLABLE".equalsIgnoreCase(item.condition())) {
                    productInternalApi.releaseStockForOrder(
                            item.productId(),
                            item.variant(),
                            item.quantity(),
                            "RETURN_RESTOCK",
                            "RETURN_REQUEST",
                            event.returnRequestId(),
                            event.userId()
                    );
                }
            }
        }

        if (event.refundAmount() != null && event.refundAmount().compareTo(BigDecimal.ZERO) > 0) {
            paymentInternalApi.createRefundForReturn(
                    event.orderId(),
                    event.returnRequestId(),
                    event.refundAmount(),
                    "Hoàn tiền đổi trả (" + event.reasonCode() + ")"
            );
        }
    }

    @DltHandler
    public void handleAftersalesDlt(Object payload, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        log.error("[DLT] Xử lý ReturnReceivedEvent thất bại từ topic {}: {}", topic, payload);
    }
}

package atmin.modules.wishlist.kafka;

import atmin.commerce.infrastructure.ProcessedEventRepository;
import atmin.common.event.CommerceEvents;
import atmin.common.event.CommerceEvents.ProductPriceDroppedEvent;
import atmin.common.event.CommerceEvents.VariantRestockedEvent;
import atmin.modules.wishlist.service.WishlistNotificationService;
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

@Component
@RequiredArgsConstructor
@Slf4j
public class WishlistNotificationConsumer {

    private final WishlistNotificationService wishlistNotificationService;
    private final ProcessedEventRepository processedEventRepository;
    private final ObjectMapper objectMapper;

    @RetryableTopic(
            attempts = "3",
            backOff = @BackOff(delay = 1000, multiplier = 2.0),
            dltStrategy = DltStrategy.FAIL_ON_ERROR
    )
    @KafkaListener(
            topics = CommerceEvents.TOPIC_COMMERCE_EVENTS,
            groupId = "commerce-wishlist-group"
    )
    @Transactional
    public void handleCommerceEvent(Object payload) {
        Object unwrapped = payload;
        if (unwrapped instanceof ConsumerRecord<?, ?> rec) {
            unwrapped = rec.value();
        } else if (unwrapped instanceof Message<?> msg) {
            unwrapped = msg.getPayload();
        }
        if (unwrapped == null) {
            return;
        }

        JsonNode root = unwrapped instanceof String s
                ? objectMapper.readTree(s)
                : objectMapper.valueToTree(unwrapped);

        String eventType = root.hasNonNull("eventType") ? root.get("eventType").asString() : null;
        if (!"VARIANT_RESTOCKED".equalsIgnoreCase(eventType)
                && !"PRODUCT_PRICE_DROPPED".equalsIgnoreCase(eventType)) {
            return;
        }

        String eventId = root.hasNonNull("eventId") ? root.get("eventId").asString() : null;
        if (eventId != null && !processedEventRepository.tryAcquire("wishlist:" + eventId)) {
            log.info("[Wishlist Idempotency] Bỏ qua sự kiện trùng lặp {} ({})", eventId, eventType);
            return;
        }

        JsonNode data = root.has("data") ? root.get("data") : root;
        if ("VARIANT_RESTOCKED".equalsIgnoreCase(eventType)) {
            VariantRestockedEvent event = objectMapper.treeToValue(data, VariantRestockedEvent.class);
            wishlistNotificationService.handleVariantRestocked(event);
        } else {
            ProductPriceDroppedEvent event = objectMapper.treeToValue(data, ProductPriceDroppedEvent.class);
            wishlistNotificationService.handleProductPriceDropped(event);
        }
    }

    @DltHandler
    public void handleWishlistDlt(Object payload, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        log.error("[Wishlist DLT] Xử lý thông báo wishlist thất bại từ topic {}: {}", topic, payload);
    }
}

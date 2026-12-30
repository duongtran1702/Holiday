package atmin.modules.notification.kafka;

import atmin.modules.notification.api.NotificationInternalApi;
import atmin.modules.notification.entity.RealtimeProcessedEvent;
import atmin.modules.notification.repository.RealtimeProcessedEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.kafka.annotation.BackOff;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.DltStrategy;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationKafkaConsumer {

    private final NotificationInternalApi notificationInternalApi;
    private final RealtimeProcessedEventRepository processedEventRepository;
    private final ObjectMapper objectMapper;

    @RetryableTopic(
            attempts = "3",
            backOff = @BackOff(delay = 1000, multiplier = 2.0),
            dltStrategy = DltStrategy.FAIL_ON_ERROR
    )
    @KafkaListener(
            topics = {"commerce.events", "aftersales.events", "payment-success-topic"},
            groupId = "realtime-service-group"
    )
    public void handleDomainEvent(String rawPayload,
                                  @Header(name = KafkaHeaders.RECEIVED_TOPIC, required = false) String topic) {
        if (rawPayload == null || rawPayload.isBlank()) {
            return;
        }
        JsonNode root = objectMapper.readTree(rawPayload);
        String eventType = textOrNull(root, "eventType");
        if (eventType == null && "payment-success-topic".equals(topic)) {
            eventType = "PAYMENT_SUCCEEDED";
        }
        if (eventType == null) {
            log.debug("[Realtime Kafka] Bỏ qua message không có eventType trên topic {}", topic);
            return;
        }

        JsonNode data = root.has("data") ? root.get("data")
                : (root.has("payload") ? root.get("payload") : root);

        String eventId = resolveEventId(root, data, eventType);
        if (!tryAcquireEvent(eventId)) {
            log.info("[Idempotency] Bỏ qua event trùng lặp {} ({})", eventId, eventType);
            return;
        }

        routeEvent(eventType, data);
    }

    @DltHandler
    public void handleNotificationDlt(String payload, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        log.error("[DLT] Xử lý notification thất bại từ topic {}: {}", topic, payload);
    }

    private void routeEvent(String eventType, JsonNode data) {
        switch (eventType.toUpperCase()) {
            case "ORDER_CREATED" -> {
                String orderId = textOrDefault(data, "orderId", UUID.randomUUID().toString());
                String orderCode = textOrDefault(data, "orderCode", orderId);
                String userId = textOrNull(data, "userId");
                String amount = textOrDefault(data, "totalAmount", "0");
                notificationInternalApi.createNotification(
                        "ORDER_CREATED", "ORDER", orderId,
                        "Đơn hàng mới #" + orderCode,
                        "Khách hàng vừa đặt đơn #" + orderCode + " trị giá " + amount + "đ.",
                        "INFO", "ADMIN", userId, "/admin/orders?id=" + orderId, null);
            }
            case "ORDER_STATUS_CHANGED" -> {
                String orderId = textOrDefault(data, "orderId", UUID.randomUUID().toString());
                String orderCode = textOrDefault(data, "orderCode", orderId);
                String newStatus = textOrDefault(data, "newStatus", "");
                notificationInternalApi.createNotification(
                        "ORDER_STATUS_CHANGED_" + newStatus, "ORDER", orderId,
                        "Cập nhật trạng thái đơn #" + orderCode,
                        "Đơn hàng #" + orderCode + " đã chuyển sang trạng thái " + newStatus + ".",
                        "INFO", "ADMIN", null, "/admin/orders?id=" + orderId, null);
            }
            case "ORDER_CANCELLED" -> {
                String orderId = textOrDefault(data, "orderId", UUID.randomUUID().toString());
                String orderCode = textOrDefault(data, "orderCode", orderId);
                String userId = textOrNull(data, "userId");
                String reason = textOrDefault(data, "reason", "Đơn hàng đã bị hủy");
                notificationInternalApi.createNotification(
                        "ORDER_CANCELLED", "ORDER", orderId,
                        "Đơn hàng #" + orderCode + " đã hủy",
                        reason,
                        "WARNING", "ADMIN", userId, "/admin/orders?id=" + orderId, null);
            }
            case "PAYMENT_SUCCEEDED" -> {
                String orderCode = textOrDefault(data, "orderCode", "");
                String userId = textOrNull(data, "userId");
                String amount = textOrDefault(data, "totalAmount", "0");
                notificationInternalApi.createNotification(
                        "ORDER_PAYMENT_SUCCESS", "ORDER", orderCode,
                        "Thanh toán đơn hàng thành công",
                        "Đơn hàng #" + orderCode + " đã được thanh toán thành công với số tiền " + amount + "đ.",
                        "INFO", "ADMIN", userId, "/admin/orders/" + orderCode, null);
            }
            case "PAYMENT_ANOMALY" -> {
                String anomalyId = textOrDefault(data, "anomalyId", UUID.randomUUID().toString());
                String orderCode = textOrDefault(data, "orderCode", "");
                String type = textOrDefault(data, "type", "ANOMALY");
                notificationInternalApi.createNotification(
                        "PAYMENT_ANOMALY", "PAYMENT", anomalyId,
                        "Bất thường thanh toán đơn #" + orderCode,
                        "Phát hiện bất thường thanh toán (" + type + ") cho đơn #" + orderCode + ".",
                        "ALERT", "ADMIN", null, "/admin/payments/anomalies", null);
            }
            case "LOW_STOCK" -> {
                String variantId = textOrDefault(data, "variantId", UUID.randomUUID().toString());
                String sku = textOrDefault(data, "sku", variantId);
                String qty = textOrDefault(data, "quantity", "0");
                notificationInternalApi.createNotification(
                        "LOW_STOCK", "VARIANT", variantId,
                        "Cảnh báo sắp hết hàng: " + sku,
                        "Biến thể SKU " + sku + " chỉ còn " + qty + " sản phẩm trong kho.",
                        "WARNING", "ADMIN", null, "/admin/inventory", null);
            }
            case "RETURN_REQUESTED" -> {
                String retId = textOrDefault(data, "returnRequestId", UUID.randomUUID().toString());
                String userId = textOrNull(data, "userId");
                String reasonCode = textOrDefault(data, "reasonCode", "");
                notificationInternalApi.createNotification(
                        "RETURN_REQUESTED", "RETURN_REQUEST", retId,
                        "Yêu cầu đổi trả mới",
                        "Khách hàng vừa gửi yêu cầu đổi trả (" + reasonCode + ").",
                        "INFO", "ADMIN", userId, "/admin/returns", null);
            }
            case "RETURN_STATUS_CHANGED" -> {
                String retId = textOrDefault(data, "returnRequestId", UUID.randomUUID().toString());
                String userId = textOrNull(data, "userId");
                String newStatus = textOrDefault(data, "newStatus", "");
                notificationInternalApi.createNotification(
                        "RETURN_STATUS_" + newStatus, "RETURN_REQUEST", retId,
                        "Cập nhật yêu cầu đổi trả",
                        "Yêu cầu đổi trả đã chuyển sang trạng thái " + newStatus + ".",
                        "INFO", userId != null ? "CUSTOMER" : "ADMIN", userId, "/returns", null);
            }
            case "RETURN_RECEIVED" -> {
                String retId = textOrDefault(data, "returnRequestId", UUID.randomUUID().toString());
                String userId = textOrNull(data, "userId");
                notificationInternalApi.createNotification(
                        "RETURN_RECEIVED", "RETURN_REQUEST", retId,
                        "Đã nhận hàng đổi trả",
                        "Kho đã tiếp nhận hàng hoàn trả cho yêu cầu " + retId + ".",
                        "INFO", "ADMIN", userId, "/admin/payments/refunds", null);
            }
            case "REFUND_COMPLETED" -> {
                String refundId = textOrDefault(data, "refundId", UUID.randomUUID().toString());
                String userId = textOrNull(data, "userId");
                String amount = textOrDefault(data, "amount", "0");
                notificationInternalApi.createNotification(
                        "REFUND_COMPLETED", "PAYMENT_REFUND", refundId,
                        "Hoàn tiền thành công",
                        "Khoản hoàn tiền " + amount + "đ đã được xử lý.",
                        "INFO", userId != null ? "CUSTOMER" : "ADMIN", userId, "/returns", null);
            }
            default -> log.debug("[Realtime Kafka] Bỏ qua eventType không cần thông báo: {}", eventType);
        }
    }

    private boolean tryAcquireEvent(String eventId) {
        if (processedEventRepository.existsByEventId(eventId)) {
            return false;
        }
        try {
            processedEventRepository.save(RealtimeProcessedEvent.builder()
                    .eventId(eventId)
                    .processedAt(LocalDateTime.now())
                    .build());
            return true;
        } catch (DuplicateKeyException ex) {
            return false;
        }
    }

    private String resolveEventId(JsonNode root, JsonNode data, String eventType) {
        String id = textOrNull(root, "eventId");
        if (id != null) {
            return id;
        }
        String orderCode = textOrNull(data, "orderCode");
        if ("PAYMENT_SUCCEEDED".equalsIgnoreCase(eventType) && orderCode != null) {
            return "payment-success:" + orderCode;
        }
        return eventType + ":" + data.toString().hashCode();
    }

    private String textOrNull(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return null;
        }
        String val = node.get(field).asString();
        return val != null && !val.isBlank() ? val : null;
    }

    private String textOrDefault(JsonNode node, String field, String fallback) {
        String val = textOrNull(node, field);
        return val != null ? val : fallback;
    }
}

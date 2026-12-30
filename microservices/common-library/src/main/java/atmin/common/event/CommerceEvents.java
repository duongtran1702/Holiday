package atmin.common.event;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public class CommerceEvents {

    public static final String TOPIC_COMMERCE_EVENTS = "commerce.events";
    public static final String TOPIC_AUDIT_EVENTS = "audit.events";

    public record LowStockEvent(
            String productId,
            String variantId,
            String sku,
            String size,
            String color,
            Integer quantity,
            Integer threshold
    ) implements Serializable {}

    public record PaymentAnomalyEvent(
            String anomalyId,
            Long orderCode,
            BigDecimal expectedAmount,
            BigDecimal receivedAmount,
            String type
    ) implements Serializable {}

    public record PaymentSucceededEvent(
            String orderId,
            Long orderCode,
            String userId,
            String transactionReference,
            String invoiceNumber,
            LocalDateTime issuedDate,
            BigDecimal totalAmount
    ) implements Serializable {}

    public record AuditRecordedEvent(
            String eventId,
            String sourceService,
            String actorId,
            String action,
            String entityType,
            String entityId,
            String summary,
            String ip
    ) implements Serializable {}

    public record VariantRestockedEvent(
            String productId,
            String productName,
            String variantId,
            String sku,
            String size,
            String color,
            Integer previousQuantity,
            Integer newQuantity
    ) implements Serializable {}

    public record ProductPriceDroppedEvent(
            String productId,
            String productName,
            BigDecimal oldEffectivePrice,
            BigDecimal newEffectivePrice,
            Integer discountPercent
    ) implements Serializable {}
}

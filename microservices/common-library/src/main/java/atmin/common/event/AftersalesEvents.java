package atmin.common.event;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;

public class AftersalesEvents {

    public static final String TOPIC_AFTERSALES_EVENTS = "aftersales.events";

    public record ReturnedLineItem(
            String productId,
            String variant,
            Integer quantity,
            String condition
    ) implements Serializable {}

    public record ReturnRequestedEvent(
            String returnRequestId,
            String orderId,
            String userId,
            String reasonCode
    ) implements Serializable {}

    public record ReturnStatusChangedEvent(
            String returnRequestId,
            String orderId,
            String userId,
            String oldStatus,
            String newStatus
    ) implements Serializable {}

    public record ReturnReceivedEvent(
            String returnRequestId,
            String orderId,
            String userId,
            String reasonCode,
            BigDecimal refundAmount,
            List<ReturnedLineItem> items
    ) implements Serializable {}

    public record RefundCompletedEvent(
            String refundId,
            String orderId,
            String returnRequestId,
            String userId,
            BigDecimal amount
    ) implements Serializable {}
}

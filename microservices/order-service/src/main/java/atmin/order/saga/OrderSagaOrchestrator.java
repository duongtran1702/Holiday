package atmin.order.saga;

import atmin.common.event.OrderEvents.OrderCancelledEvent;
import atmin.common.event.SagaCommands.StockReservationFailedEvent;
import atmin.common.event.SagaCommands.VoucherApplicationFailedEvent;
import atmin.modules.order.entity.OrderStatus;
import atmin.modules.order.outbox.OutboxService;
import atmin.modules.order.repository.OrderRepository;
import atmin.modules.order.repository.ProcessedEventRepository;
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

@Component
@RequiredArgsConstructor
@Slf4j
public class OrderSagaOrchestrator {

    private final OrderRepository orderRepository;
    private final OutboxService outboxService;
    private final ProcessedEventRepository processedEventRepository;

    @RetryableTopic(
            attempts = "3",
            backOff = @BackOff(delay = 1000, multiplier = 2.0),
            dltStrategy = DltStrategy.FAIL_ON_ERROR
    )
    @KafkaListener(topics = "stock-reservation-failed-topic", groupId = "order-service-group")
    @Transactional
    public void handleStockReservationFailed(StockReservationFailedEvent event) {
        if (!processedEventRepository.tryAcquire("stock-failed:" + event.sagaId())) {
            log.info("[Saga {}] Bỏ qua StockReservationFailedEvent trùng lặp cho order {}", event.sagaId(), event.orderId());
            return;
        }
        log.warn("[Saga {}] Stock reservation failed for order {}: {}. Triggering Compensation...",
                event.sagaId(), event.orderId(), event.reason());
        compensateOrder(event.orderId(), "Hết hàng tồn kho: " + event.reason());
    }

    @RetryableTopic(
            attempts = "3",
            backOff = @BackOff(delay = 1000, multiplier = 2.0),
            dltStrategy = DltStrategy.FAIL_ON_ERROR
    )
    @KafkaListener(topics = "voucher-failed-topic", groupId = "order-service-group")
    @Transactional
    public void handleVoucherApplicationFailed(VoucherApplicationFailedEvent event) {
        if (!processedEventRepository.tryAcquire("voucher-failed:" + event.sagaId())) {
            log.info("[Saga {}] Bỏ qua VoucherApplicationFailedEvent trùng lặp cho order {}", event.sagaId(), event.orderId());
            return;
        }
        log.warn("[Saga {}] Voucher application failed for order {}: {}. Triggering Compensation...",
                event.sagaId(), event.orderId(), event.reason());
        compensateOrder(event.orderId(), "Mã giảm giá không hợp lệ: " + event.reason());
    }

    @DltHandler
    public void handleSagaDlt(Object payload, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        log.error("[DLT] Nhận message Saga compensation lỗi từ topic {}: {}", topic, payload);
    }

    private void compensateOrder(String orderId, String reason) {
        orderRepository.findById(orderId).ifPresent(order -> {
            if (order.getStatus() != OrderStatus.CANCELLED) {
                order.setStatus(OrderStatus.CANCELLED);
                orderRepository.save(order);
                OrderCancelledEvent cancelledEvent = new OrderCancelledEvent(
                        order.getId(), order.getId(), order.getOrderCode(), order.getUserId(), reason);
                outboxService.recordEvent("ORDER", order.getId(), "ORDER_CANCELLED", "order-cancelled-topic", cancelledEvent);
                log.info("Order {} compensated to CANCELLED via Outbox. Reason: {}", orderId, reason);
            }
        });
    }
}

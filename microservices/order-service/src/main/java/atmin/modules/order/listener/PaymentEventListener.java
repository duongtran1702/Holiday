package atmin.modules.order.listener;

import atmin.common.event.PaymentSuccessEvent;
import atmin.modules.order.entity.Order;
import atmin.modules.order.entity.OrderStatus;
import atmin.modules.order.repository.OrderRepository;
import atmin.modules.order.repository.ProcessedEventRepository;
import atmin.modules.order.service.IOrderEmailService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Hibernate;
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
public class PaymentEventListener {

    private final OrderRepository orderRepository;
    private final ProcessedEventRepository processedEventRepository;
    private final IOrderEmailService orderEmailService;

    @RetryableTopic(
            attempts = "3",
            backOff = @BackOff(delay = 1000, multiplier = 2.0),
            dltStrategy = DltStrategy.FAIL_ON_ERROR
    )
    @KafkaListener(topics = "payment-success-topic", groupId = "order-service-group")
    @Transactional
    public void handlePaymentSuccess(PaymentSuccessEvent event) {
        if (!processedEventRepository.tryAcquire("payment-success:" + event.orderCode())) {
            log.info("Bỏ qua PaymentSuccessEvent trùng lặp cho orderCode {}", event.orderCode());
            return;
        }
        log.info("Received PaymentSuccessEvent for orderCode {}", event.orderCode());

        Order order = orderRepository.findByOrderCode(event.orderCode())
                .orElseThrow(() -> new RuntimeException("Order not found: " + event.orderCode()));

        if (order.getStatus() == OrderStatus.PENDING_PAYMENT) {
            order.setStatus(OrderStatus.PAID);
            orderRepository.save(order);
            log.info("Order {} status updated to PAID", event.orderCode());

            Hibernate.initialize(order.getOrderItems());
            orderEmailService.sendPaymentSuccessEmail(
                    order,
                    event.invoiceNumber(),
                    event.issuedDate(),
                    event.totalAmount(),
                    event.transactionReference()
            );
        } else {
            log.warn("Order {} is not in PENDING_PAYMENT status, it is {}", event.orderCode(), order.getStatus());
        }
    }

    @DltHandler
    public void handlePaymentDlt(PaymentSuccessEvent event, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        log.error("[DLT] Xử lý PaymentSuccessEvent thất bại từ topic {} cho orderCode {}",
                topic, event != null ? event.orderCode() : null);
    }
}

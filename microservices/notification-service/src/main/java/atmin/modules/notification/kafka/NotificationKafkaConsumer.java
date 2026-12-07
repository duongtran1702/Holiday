package atmin.modules.notification.kafka;

import atmin.common.event.PaymentSuccessEvent;
import atmin.modules.notification.api.NotificationInternalApi;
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

@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationKafkaConsumer {

    private final NotificationInternalApi notificationInternalApi;

    @RetryableTopic(
            attempts = "3",
            backOff = @BackOff(delay = 1000, multiplier = 2.0),
            dltStrategy = DltStrategy.FAIL_ON_ERROR
    )
    @KafkaListener(topics = "payment-success-topic", groupId = "notification-service-group")
    public void handlePaymentSuccessEvent(PaymentSuccessEvent event) {
        log.info("Received PaymentSuccessEvent for orderCode: {}, amount: {}", event.orderCode(), event.totalAmount());
        notificationInternalApi.createNotification(
                "ORDER_PAYMENT_SUCCESS",
                "ORDER",
                String.valueOf(event.orderCode()),
                "Thanh toán đơn hàng thành công",
                "Đơn hàng #" + event.orderCode() + " đã được thanh toán thành công với số tiền " + event.totalAmount() + "đ.",
                "INFO",
                "ADMIN",
                null,
                "/admin/orders/" + event.orderCode(),
                null
        );
    }

    @DltHandler
    public void handleNotificationDlt(PaymentSuccessEvent event, @Header(KafkaHeaders.RECEIVED_TOPIC) String topic) {
        log.error("[DLT] Xử lý PaymentSuccessEvent notification thất bại từ topic {} cho orderCode {}",
                topic, event != null ? event.orderCode() : null);
    }
}

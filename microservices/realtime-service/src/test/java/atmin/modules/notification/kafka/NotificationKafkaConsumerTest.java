package atmin.modules.notification.kafka;

import atmin.modules.notification.api.NotificationInternalApi;
import atmin.modules.notification.entity.RealtimeProcessedEvent;
import atmin.modules.notification.repository.RealtimeProcessedEventRepository;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class NotificationKafkaConsumerTest {

    @Test
    void routesCommerceAndAftersalesEventsAndDeduplicatesByEventId() {
        NotificationInternalApi notificationApi = mock(NotificationInternalApi.class);
        RealtimeProcessedEventRepository processedRepo = mock(RealtimeProcessedEventRepository.class);
        NotificationKafkaConsumer consumer = new NotificationKafkaConsumer(
                notificationApi, processedRepo, new ObjectMapper());

        when(processedRepo.existsByEventId("evt-1")).thenReturn(false).thenReturn(true);
        String commerceLowStock = """
                {"eventId":"evt-1","eventType":"LOW_STOCK","data":{"variantId":"var-1","sku":"POLO-M-DEN","quantity":2}}
                """;

        consumer.handleDomainEvent(commerceLowStock, "commerce.events");
        consumer.handleDomainEvent(commerceLowStock, "commerce.events");

        verify(processedRepo, times(1)).save(any(RealtimeProcessedEvent.class));
        verify(notificationApi, times(1)).createNotification(
                eq("LOW_STOCK"), eq("VARIANT"), eq("var-1"),
                contains("POLO-M-DEN"), contains("2"), eq("WARNING"),
                eq("ADMIN"), isNull(), eq("/admin/inventory"), isNull());

        when(processedRepo.existsByEventId("evt-2")).thenReturn(false);
        String aftersalesRefund = """
                {"eventId":"evt-2","eventType":"REFUND_COMPLETED","data":{"refundId":"ref-9","userId":"u-9","amount":190000}}
                """;
        consumer.handleDomainEvent(aftersalesRefund, "commerce.events");
        verify(notificationApi).createNotification(
                eq("REFUND_COMPLETED"), eq("PAYMENT_REFUND"), eq("ref-9"),
                anyString(), contains("190000"), eq("INFO"),
                eq("CUSTOMER"), eq("u-9"), eq("/returns"), isNull());
    }
}

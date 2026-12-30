package atmin.modules.wishlist.service;

import atmin.commerce.infrastructure.ProcessedEventRepository;
import atmin.common.event.CommerceEvents.ProductPriceDroppedEvent;
import atmin.common.event.CommerceEvents.VariantRestockedEvent;
import atmin.modules.notification.api.NotificationInternalApi;
import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import atmin.modules.wishlist.entity.WishlistItem;
import atmin.modules.wishlist.kafka.WishlistNotificationConsumer;
import atmin.modules.wishlist.repository.WishlistItemRepository;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WishlistNotificationFlowTest {

    @Test
    void restockEventNotifiesWaitersInFifoOrderUpToNewQuantityAndTurnsOffNotifyStockOnce() {
        WishlistItemRepository repo = mock(WishlistItemRepository.class);
        UserInternalApi userApi = mock(UserInternalApi.class);
        NotificationInternalApi notificationApi = mock(NotificationInternalApi.class);
        WishlistEmailService emailService = mock(WishlistEmailService.class);

        WishlistNotificationService service = new WishlistNotificationService(
                repo, userApi, notificationApi, emailService);

        WishlistItem waiter1 = WishlistItem.builder()
                .id("w1").userId("u1").productId("prod-1").size("M").color("Đen")
                .notifyStock(true).createdAt(LocalDateTime.now().minusDays(2)).build();
        WishlistItem waiter2 = WishlistItem.builder()
                .id("w2").userId("u2").productId("prod-1").size("M").color("Đen")
                .notifyStock(true).createdAt(LocalDateTime.now().minusDays(1)).build();
        WishlistItem waiter3 = WishlistItem.builder()
                .id("w3").userId("u3").productId("prod-1").size("M").color("Đen")
                .notifyStock(true).createdAt(LocalDateTime.now()).build();

        when(repo.findByProductIdAndSizeAndColorAndNotifyStockTrueOrderByCreatedAtAsc("prod-1", "M", "Đen"))
                .thenReturn(List.of(waiter1, waiter2, waiter3));
        when(userApi.getUsersByIds(List.of("u1", "u2"))).thenReturn(List.of(
                UserDto.builder().id("u1").email("u1@holiday.com").fullName("An").build(),
                UserDto.builder().id("u2").email("u2@holiday.com").fullName("Bình").build()
        ));

        service.handleVariantRestocked(new VariantRestockedEvent(
                "prod-1", "Áo Len Cashmere", "var-1", "LEN-M-DEN", "M", "Đen", 0, 2));

        assertFalse(waiter1.isNotifyStock());
        assertNotNull(waiter1.getLastStockNotifiedAt());
        assertFalse(waiter2.isNotifyStock());
        assertTrue(waiter3.isNotifyStock());
        assertNull(waiter3.getLastStockNotifiedAt());

        verify(userApi, times(1)).getUsersByIds(List.of("u1", "u2"));
        verify(notificationApi, times(2)).createNotification(
                eq("WISHLIST_RESTOCKED"), eq("PRODUCT"), eq("prod-1"),
                anyString(), anyString(), eq("INFO"), eq("CUSTOMER"), anyString(),
                contains("productId=prod-1"), isNull());
        verify(emailService, times(2)).sendWishlistAlertEmail(
                any(UserDto.class), eq("WISHLIST_RESTOCKED"), anyString(), anyString(),
                eq("M"), eq("Đen"), anyString(), isNull());
    }

    @Test
    void priceDroppedEventNotifiesWatchersOncePerLowerPriceAndBatchFetchesUsers() {
        WishlistItemRepository repo = mock(WishlistItemRepository.class);
        UserInternalApi userApi = mock(UserInternalApi.class);
        NotificationInternalApi notificationApi = mock(NotificationInternalApi.class);
        WishlistEmailService emailService = mock(WishlistEmailService.class);

        WishlistNotificationService service = new WishlistNotificationService(
                repo, userApi, notificationApi, emailService);

        WishlistItem watcher = WishlistItem.builder()
                .id("w1").userId("u1").productId("prod-1").size("L").color("Trắng")
                .notifyPrice(true).priceAtSave(BigDecimal.valueOf(500_000))
                .build();
        WishlistItem alreadyNotifiedSamePrice = WishlistItem.builder()
                .id("w2").userId("u2").productId("prod-1").size("M").color("Trắng")
                .notifyPrice(true).priceAtSave(BigDecimal.valueOf(500_000))
                .lastNotifiedPrice(BigDecimal.valueOf(350_000))
                .build();

        when(repo.findByProductIdAndNotifyPriceTrue("prod-1"))
                .thenReturn(List.of(watcher, alreadyNotifiedSamePrice));
        when(userApi.getUsersByIds(List.of("u1"))).thenReturn(List.of(
                UserDto.builder().id("u1").email("u1@holiday.com").fullName("An").build()
        ));

        service.handleProductPriceDropped(new ProductPriceDroppedEvent(
                "prod-1", "Áo Sơ Mi", BigDecimal.valueOf(500_000), BigDecimal.valueOf(350_000), 30));

        assertEquals(BigDecimal.valueOf(350_000), watcher.getLastNotifiedPrice());
        verify(userApi, times(1)).getUsersByIds(List.of("u1"));
        verify(notificationApi, times(1)).createNotification(
                eq("WISHLIST_PRICE_DROPPED"), eq("PRODUCT"), eq("prod-1"),
                anyString(), contains("30%"), eq("INFO"), eq("CUSTOMER"), eq("u1"),
                contains("productId=prod-1"), isNull());
        verify(emailService, times(1)).sendWishlistAlertEmail(
                any(UserDto.class), eq("WISHLIST_PRICE_DROPPED"), anyString(), anyString(),
                eq("L"), eq("Trắng"), anyString(), eq("30"));
    }

    @Test
    void kafkaConsumerDeduplicatesSameEventIdViaProcessedEventRepository() {
        WishlistNotificationService notificationService = mock(WishlistNotificationService.class);
        ProcessedEventRepository processedRepo = mock(ProcessedEventRepository.class);
        WishlistNotificationConsumer consumer = new WishlistNotificationConsumer(
                notificationService, processedRepo, new ObjectMapper());

        when(processedRepo.tryAcquire("wishlist:evt-100")).thenReturn(true).thenReturn(false);

        String payload = """
                {
                  "eventId": "evt-100",
                  "eventType": "VARIANT_RESTOCKED",
                  "data": {
                    "productId": "prod-1",
                    "productName": "Áo Polo",
                    "variantId": "var-1",
                    "sku": "POLO-M-DEN",
                    "size": "M",
                    "color": "Đen",
                    "previousQuantity": 0,
                    "newQuantity": 5
                  }
                }
                """;

        consumer.handleCommerceEvent(payload);
        consumer.handleCommerceEvent(payload);

        verify(notificationService, times(1)).handleVariantRestocked(any(VariantRestockedEvent.class));
    }
}

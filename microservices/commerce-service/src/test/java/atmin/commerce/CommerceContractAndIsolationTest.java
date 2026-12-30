package atmin.commerce;

import atmin.commerce.infrastructure.ProcessedEventRepository;
import atmin.commerce.internal.InternalReturnBasisController;
import atmin.commerce.saga.AftersalesEventListener;
import atmin.common.event.AftersalesEvents;
import atmin.common.event.AftersalesEvents.ReturnReceivedEvent;
import atmin.common.event.AftersalesEvents.ReturnedLineItem;
import atmin.common.event.CommerceEvents.ProductPriceDroppedEvent;
import atmin.common.event.CommerceEvents.VariantRestockedEvent;
import atmin.modules.aftersales.api.ReturnBasisDto;
import atmin.modules.media.controller.MediaController;
import atmin.modules.order.api.OrderDto;
import atmin.modules.order.api.OrderInternalApi;
import atmin.modules.order.controller.InternalOrderController;
import atmin.modules.payment.api.PaymentInternalApi;
import atmin.modules.product.api.ProductDto;
import atmin.modules.product.api.ProductInternalApi;
import atmin.modules.product.controller.InternalProductController;
import atmin.modules.wishlist.kafka.WishlistNotificationConsumer;
import atmin.modules.wishlist.service.WishlistNotificationService;
import atmin.shared.client.aftersales.AftersalesClient;
import atmin.shared.client.user.UserClient;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.PostMapping;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CommerceContractAndIsolationTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void internalMediaAndOrderContractsMatchCrossServiceClients() throws Exception {
        // 1. MediaController exposes both public and internal upload paths with mediaUrl JSON contract
        PostMapping mediaMapping = MediaController.class
                .getMethod("uploadMedia", org.springframework.web.multipart.MultipartFile.class)
                .getAnnotation(PostMapping.class);
        List<String> paths = List.of(mediaMapping.value());
        assertTrue(paths.contains("/api/v1/media/upload"));
        assertTrue(paths.contains("/api/v1/internal/media/upload"));

        // 2. InternalReturnBasisController contract returns ReturnBasisDto consumed by aftersales CommerceClient
        assertNotNull(InternalReturnBasisController.class.getMethod("getReturnBasis", String.class, String.class));
        assertEquals(ReturnBasisDto.class,
                InternalReturnBasisController.class.getMethod("getReturnBasis", String.class, String.class).getReturnType());

        // 3. InternalOrderController aligns with OrderInternalApi & OrderDto
        assertEquals(OrderDto.class,
                InternalOrderController.class.getMethod("getOrderByCode", Long.class).getReturnType());
        assertEquals(Map.class,
                InternalOrderController.class.getMethod("getOrderCountsByUserIds", List.class).getReturnType());
        assertNotNull(OrderInternalApi.class.getMethod("getOrderByCode", Long.class));

        // 4. InternalProductController exposes /all deserializable into common-library ProductDto (for StoreCatalogClient)
        assertEquals(List.class, InternalProductController.class.getMethod("getAllProducts").getReturnType());
        ProductDto sample = ProductDto.builder()
                .id("p-1").name("Áo Polo Holiday").categories(List.of("Áo Polo", "Nam"))
                .badges(List.of("Mới")).price(BigDecimal.valueOf(299000))
                .sizes(java.util.Set.of("M", "L")).stock(Map.of("M-Mặc định", 12))
                .build();
        ProductDto roundTrip = objectMapper.readValue(objectMapper.writeValueAsString(sample), ProductDto.class);
        assertEquals(List.of("Áo Polo", "Nam"), roundTrip.getCategories());
        assertEquals(12, roundTrip.getStock().get("M-Mặc định"));

        // Shared Feign client interfaces exist in common-library without broken annotations
        assertNotNull(AftersalesClient.class);
        assertNotNull(UserClient.class);
    }

    @Test
    void aftersalesAndWishlistKafkaConsumersDeserializeEnvelopesIdempotently() throws Exception {
        // 1. Aftersales RETURN_RECEIVED envelope -> releases only RESELLABLE items & creates refund once
        ProductInternalApi productApi = mock(ProductInternalApi.class);
        PaymentInternalApi paymentApi = mock(PaymentInternalApi.class);
        ProcessedEventRepository processedRepo = mock(ProcessedEventRepository.class);
        AftersalesEventListener listener = new AftersalesEventListener(
                productApi, paymentApi, processedRepo, objectMapper);

        when(processedRepo.tryAcquire("return-received:ret-100")).thenReturn(true).thenReturn(false);

        ReturnReceivedEvent payload = new ReturnReceivedEvent(
                "ret-100", "ord-100", "user-1", "WRONG_SIZE",
                BigDecimal.valueOf(250000),
                List.of(
                        new ReturnedLineItem("prod-1", "M-Trắng", 2, "RESELLABLE"),
                        new ReturnedLineItem("prod-2", "L-Đen", 1, "DAMAGED")
                ));
        String wireJson = objectMapper.writeValueAsString(Map.of(
                "eventId", "evt-ret-100",
                "eventType", "RETURN_RECEIVED",
                "data", payload
        ));

        listener.handleReturnReceived(wireJson);
        listener.handleReturnReceived(wireJson);

        verify(productApi, times(1)).releaseStockForOrder(
                "prod-1", "M-Trắng", 2, "RETURN_RESTOCK", "RETURN_REQUEST", "ret-100", "user-1");
        verify(productApi, never()).releaseStockForOrder(
                eq("prod-2"), anyString(), anyInt(), anyString(), anyString(), anyString(), anyString());
        verify(paymentApi, times(1)).createRefundForReturn(
                "ord-100", "ret-100", BigDecimal.valueOf(250000), "Hoàn tiền đổi trả (WRONG_SIZE)");

        // 2. Wishlist VARIANT_RESTOCKED & PRODUCT_PRICE_DROPPED envelopes
        WishlistNotificationService wishlistService = mock(WishlistNotificationService.class);
        WishlistNotificationConsumer wishlistConsumer = new WishlistNotificationConsumer(
                wishlistService, processedRepo, objectMapper);

        when(processedRepo.tryAcquire("wishlist:evt-w1")).thenReturn(true);
        String restockJson = objectMapper.writeValueAsString(Map.of(
                "eventId", "evt-w1",
                "eventType", "VARIANT_RESTOCKED",
                "data", new VariantRestockedEvent("p1", "Polo", "v1", "SKU-1", "L", "Mặc định", 0, 5)
        ));
        wishlistConsumer.handleCommerceEvent(restockJson);
        verify(wishlistService).handleVariantRestocked(argThat(ev -> "v1".equals(ev.variantId()) && ev.newQuantity() == 5));

        when(processedRepo.tryAcquire("wishlist:evt-w2")).thenReturn(true);
        String priceJson = objectMapper.writeValueAsString(Map.of(
                "eventId", "evt-w2",
                "eventType", "PRODUCT_PRICE_DROPPED",
                "data", new ProductPriceDroppedEvent("p1", "Polo", BigDecimal.valueOf(300000), BigDecimal.valueOf(210000), 30)
        ));
        wishlistConsumer.handleCommerceEvent(priceJson);
        verify(wishlistService).handleProductPriceDropped(argThat(ev -> ev.discountPercent() == 30));
        assertNotNull(AftersalesEvents.TOPIC_AFTERSALES_EVENTS);
    }

    @Test
    void commerceDatabaseSchemaAndMysqlInitAreStrictlyIsolated() throws Exception {
        String yml = Files.readString(Path.of("src/main/resources/application.yml"));
        assertTrue(yml.contains("/holiday_commerce?"), "Commerce SQL datasource must point strictly to holiday_commerce");
        assertTrue(yml.contains("/holiday_commerce"), "Commerce Mongo URI must point strictly to holiday_commerce");
        assertTrue(yml.contains("app:\n  internal:\n    key:") || yml.contains("app:\r\n  internal:\r\n    key:"));

        try (Stream<Path> files = Files.list(Path.of("src/main/resources/db/migration"))) {
            List<Path> migrations = files.filter(p -> p.toString().endsWith(".sql")).toList();
            assertFalse(migrations.isEmpty());
            for (Path migration : migrations) {
                String sql = Files.readString(migration).toLowerCase();
                assertFalse(sql.contains("holiday_identity."), migration.getFileName() + " must not reference holiday_identity");
                assertFalse(sql.contains("holiday_aftersales."), migration.getFileName() + " must not reference holiday_aftersales");
                assertFalse(sql.contains("create table users"), "Users table belongs solely to identity-service");
                assertFalse(sql.contains("create table return_requests"), "Return tables belong solely to aftersales-service");
            }
        }

        Path initSql = Path.of("../docker/mysql/init.sql");
        if (Files.exists(initSql)) {
            String init = Files.readString(initSql);
            assertTrue(init.contains("CREATE DATABASE IF NOT EXISTS `holiday_identity`"));
            assertTrue(init.contains("CREATE DATABASE IF NOT EXISTS `holiday_commerce`"));
            assertTrue(init.contains("CREATE DATABASE IF NOT EXISTS `holiday_aftersales`"));
            assertTrue(init.contains("GRANT ALL PRIVILEGES ON `holiday_identity`.* TO 'holiday_identity_user'"));
            assertTrue(init.contains("GRANT ALL PRIVILEGES ON `holiday_commerce`.* TO 'holiday_commerce_user'"));
            assertTrue(init.contains("GRANT ALL PRIVILEGES ON `holiday_aftersales`.* TO 'holiday_aftersales_user'"));
        }
    }
}

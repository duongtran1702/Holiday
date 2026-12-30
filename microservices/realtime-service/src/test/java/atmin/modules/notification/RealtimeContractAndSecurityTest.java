package atmin.modules.notification;

import atmin.common.event.AftersalesEvents.ReturnReceivedEvent;
import atmin.common.event.AftersalesEvents.ReturnRequestedEvent;
import atmin.common.event.CommerceEvents.PaymentAnomalyEvent;
import atmin.common.event.CommerceEvents.PaymentSucceededEvent;
import atmin.core.security.internal.InternalApiProperties;
import atmin.core.security.internal.InternalApiSecurityAutoConfiguration;
import atmin.modules.ai.client.StoreCatalogClient;
import atmin.modules.ai.config.AiProperties;
import atmin.modules.notification.api.NotificationInternalApi;
import atmin.modules.notification.controller.InternalNotificationController;
import atmin.modules.notification.entity.RealtimeProcessedEvent;
import atmin.modules.notification.kafka.NotificationKafkaConsumer;
import atmin.modules.notification.repository.RealtimeProcessedEventRepository;
import atmin.modules.product.api.ProductDto;
import atmin.shared.client.notification.NotificationClient;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RealtimeContractAndSecurityTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void notificationClientAndInternalSecurityGuardAlign() throws Exception {
        FeignClient clientAnn = NotificationClient.class.getAnnotation(FeignClient.class);
        assertEquals("/api/v1/internal/notifications", clientAnn.path());

        for (MethodPair pair : List.of(
                new MethodPair("createNotification", new Class<?>[]{
                        String.class, String.class, String.class, String.class, String.class,
                        String.class, String.class, String.class, String.class, String.class}),
                new MethodPair("resolveNotification", new Class<?>[]{String.class, String.class, String.class}))) {
            assertNotNull(NotificationClient.class.getMethod(pair.name(), pair.params()));
            assertNotNull(InternalNotificationController.class.getMethod(pair.name(), pair.params()));
        }

        PostMapping resolveClient = NotificationClient.class
                .getMethod("resolveNotification", String.class, String.class, String.class)
                .getAnnotation(PostMapping.class);
        PostMapping resolveCtrl = InternalNotificationController.class
                .getMethod("resolveNotification", String.class, String.class, String.class)
                .getAnnotation(PostMapping.class);
        assertArrayEquals(resolveClient.value(), resolveCtrl.value());

        // Enforce X-Internal-Key on /api/v1/internal/notifications
        InternalApiProperties props = new InternalApiProperties();
        props.setKey("realtime-secret");
        OncePerRequestFilter filter = new InternalApiSecurityAutoConfiguration()
                .internalApiKeyFilter(props)
                .getFilter();
        MockHttpServletRequest noKey = new MockHttpServletRequest("POST", "/api/v1/internal/notifications");
        MockHttpServletResponse noKeyRes = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);
        filter.doFilter(noKey, noKeyRes, chain);
        assertEquals(403, noKeyRes.getStatus());
        verifyNoInteractions(chain);
    }

    @Test
    void storeCatalogClientFetchesWithInternalKeyAndDeserializesProductDto() throws Exception {
        List<ProductDto> serverProducts = List.of(ProductDto.builder()
                .id("p-holiday-1")
                .name("Áo Polo Holiday Navy")
                .categories(List.of("Áo Polo", "Nam"))
                .badges(List.of("Bán chạy"))
                .price(BigDecimal.valueOf(399000))
                .salePrice(BigDecimal.valueOf(299000))
                .sizes(Set.of("S", "M", "L", "XL"))
                .stock(Map.of("M-Mặc định", 15))
                .status("ACTIVE")
                .build());
        byte[] jsonBytes = objectMapper.writeValueAsString(serverProducts).getBytes(StandardCharsets.UTF_8);

        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/api/v1/internal/products/all", exchange -> {
            String key = exchange.getRequestHeaders().getFirst("X-Internal-Key");
            if (!"test-key-xyz".equals(key)) {
                exchange.sendResponseHeaders(403, -1);
                exchange.close();
                return;
            }
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, jsonBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(jsonBytes);
            }
        });
        server.start();
        try {
            AiProperties aiProps = new AiProperties();
            aiProps.setCatalogCacheTtlSeconds(60);
            String baseUrl = "http://localhost:" + server.getAddress().getPort();
            StoreCatalogClient client = new StoreCatalogClient(aiProps, baseUrl, "test-key-xyz");

            List<ProductDto> fetched = client.fetchActiveCatalog();
            assertEquals(1, fetched.size());
            assertEquals("Áo Polo Holiday Navy", fetched.getFirst().getName());
            assertEquals(BigDecimal.valueOf(299000), fetched.getFirst().resolveEffectivePrice());
            assertEquals(15, fetched.getFirst().getStock().get("M-Mặc định"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void notificationConsumerParsesRealCommerceAndAftersalesEventPayloads() throws Exception {
        NotificationInternalApi api = mock(NotificationInternalApi.class);
        RealtimeProcessedEventRepository repo = mock(RealtimeProcessedEventRepository.class);
        NotificationKafkaConsumer consumer = new NotificationKafkaConsumer(api, repo, objectMapper);

        when(repo.existsByEventId(anyString())).thenReturn(false);

        // PaymentSucceededEvent on commerce.events
        String paymentJson = objectMapper.writeValueAsString(Map.of(
                "eventId", "evt-pay-1",
                "eventType", "PAYMENT_SUCCEEDED",
                "data", new PaymentSucceededEvent("ord-1", 1001L, "u-1", "TXN-1", "INV-1", LocalDateTime.now(), BigDecimal.valueOf(450000))
        ));
        consumer.handleDomainEvent(paymentJson, "commerce.events");
        verify(api).createNotification(
                eq("ORDER_PAYMENT_SUCCESS"), eq("ORDER"), eq("1001"),
                anyString(), contains("450000"), eq("INFO"),
                eq("ADMIN"), eq("u-1"), eq("/admin/orders/1001"), isNull());

        // PaymentAnomalyEvent
        String anomalyJson = objectMapper.writeValueAsString(Map.of(
                "eventId", "evt-anom-1",
                "eventType", "PAYMENT_ANOMALY",
                "data", new PaymentAnomalyEvent("anom-1", 1002L, BigDecimal.valueOf(500000), BigDecimal.valueOf(100000), "UNDERPAID")
        ));
        consumer.handleDomainEvent(anomalyJson, "commerce.events");
        verify(api).createNotification(
                eq("PAYMENT_ANOMALY"), eq("PAYMENT"), eq("anom-1"),
                contains("1002"), contains("UNDERPAID"), eq("ALERT"),
                eq("ADMIN"), isNull(), eq("/admin/payments/anomalies"), isNull());

        // ReturnRequestedEvent + ReturnReceivedEvent on aftersales.events
        String retReqJson = objectMapper.writeValueAsString(Map.of(
                "eventId", "evt-rr-1",
                "eventType", "RETURN_REQUESTED",
                "data", new ReturnRequestedEvent("ret-1", "ord-1", "u-1", "SIZE_FIT")
        ));
        consumer.handleDomainEvent(retReqJson, "aftersales.events");
        verify(api).createNotification(
                eq("RETURN_REQUESTED"), eq("RETURN_REQUEST"), eq("ret-1"),
                anyString(), contains("SIZE_FIT"), eq("INFO"),
                eq("ADMIN"), eq("u-1"), eq("/admin/returns"), isNull());

        String retRecJson = objectMapper.writeValueAsString(Map.of(
                "eventId", "evt-rec-1",
                "eventType", "RETURN_RECEIVED",
                "data", new ReturnReceivedEvent("ret-2", "ord-2", "u-2", "DEFECT", BigDecimal.TEN, List.of())
        ));
        consumer.handleDomainEvent(retRecJson, "aftersales.events");
        verify(api).createNotification(
                eq("RETURN_RECEIVED"), eq("RETURN_REQUEST"), eq("ret-2"),
                anyString(), contains("ret-2"), eq("INFO"),
                eq("ADMIN"), eq("u-2"), eq("/admin/payments/refunds"), isNull());
        verify(repo, times(4)).save(any(RealtimeProcessedEvent.class));
    }

    @Test
    void realtimeConfigUsesDedicatedMongoDatabaseWithNoSqlSchemas() throws Exception {
        String yml = Files.readString(Path.of("src/main/resources/application.yml"));
        assertTrue(yml.contains("/holiday_realtime"));
        assertFalse(yml.contains("jdbc:mysql"));
        assertTrue(yml.contains("app:\n  internal:\n    key:") || yml.contains("app:\r\n  internal:\r\n    key:"));
    }

    private record MethodPair(String name, Class<?>[] params) {}
}

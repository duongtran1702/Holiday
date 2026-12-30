package atmin.aftersales;

import atmin.aftersales.client.CommerceClient;
import atmin.aftersales.infrastructure.AftersalesOutboxEvent;
import atmin.aftersales.infrastructure.AftersalesOutboxEventRepository;
import atmin.aftersales.infrastructure.AftersalesOutboxPublisher;
import atmin.aftersales.infrastructure.ProcessedEventRepository;
import atmin.common.event.AftersalesEvents.RefundCompletedEvent;
import atmin.common.event.AftersalesEvents.ReturnReceivedEvent;
import atmin.common.event.AftersalesEvents.ReturnedLineItem;
import atmin.core.security.internal.InternalApiProperties;
import atmin.core.security.internal.InternalApiSecurityAutoConfiguration;
import atmin.core.security.jwt.DownstreamJwtSecurityAutoConfiguration;
import atmin.modules.aftersales.api.ReturnBasisDto;
import atmin.modules.returns.controller.InternalReturnsController;
import atmin.modules.returns.service.RefundCompletedListener;
import atmin.modules.returns.service.ReturnService;
import atmin.shared.client.aftersales.AftersalesClient;
import atmin.shared.client.aftersales.ReturnStatsDto;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AftersalesContractAndIsolationTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void downstreamSecurityAndInternalKeyGuardMatchSpecs() throws Exception {
        // DownstreamJwtSecurityAutoConfiguration must allow /internal/** as well as /api/v1/internal/**
        String downstreamSrc = Files.readString(Path.of(
                "../common-library/src/main/java/atmin/core/security/jwt/DownstreamJwtSecurityAutoConfiguration.java"));
        assertTrue(downstreamSrc.contains("\"/api/v1/internal/**\""));
        assertTrue(downstreamSrc.contains("\"/internal/**\""));

        // InternalApiSecurityAutoConfiguration enforces X-Internal-Key on both prefixes
        InternalApiProperties props = new InternalApiProperties();
        props.setKey("aftersales-secret");
        OncePerRequestFilter filter = new InternalApiSecurityAutoConfiguration()
                .internalApiKeyFilter(props)
                .getFilter();

        for (String path : List.of("/api/v1/internal/stats/returns", "/internal/stats/returns")) {
            MockHttpServletRequest unauth = new MockHttpServletRequest("GET", path);
            MockHttpServletResponse unauthRes = new MockHttpServletResponse();
            FilterChain blocked = mock(FilterChain.class);
            filter.doFilter(unauth, unauthRes, blocked);
            assertEquals(403, unauthRes.getStatus());
            verifyNoInteractions(blocked);

            MockHttpServletRequest auth = new MockHttpServletRequest("GET", path);
            auth.addHeader(InternalApiProperties.HEADER_NAME, "aftersales-secret");
            MockHttpServletResponse authRes = new MockHttpServletResponse();
            FilterChain allowed = mock(FilterChain.class);
            filter.doFilter(auth, authRes, allowed);
            verify(allowed).doFilter(auth, authRes);
        }
    }

    @Test
    void aftersalesAndCommerceContractsAndKafkaPayloadsAlign() throws Exception {
        // 1. AftersalesClient matches InternalReturnsController endpoints and DTOs
        GetMapping openOrdersClient = AftersalesClient.class.getMethod("getOpenReturnOrders", List.class)
                .getAnnotation(GetMapping.class);
        GetMapping openOrdersCtrl = InternalReturnsController.class.getMethod("getOpenReturnOrders", List.class)
                .getAnnotation(GetMapping.class);
        assertArrayEquals(openOrdersClient.value(), openOrdersCtrl.value());

        GetMapping statsClient = AftersalesClient.class.getMethod("getReturnStats").getAnnotation(GetMapping.class);
        GetMapping statsCtrl = InternalReturnsController.class.getMethod("getReturnStats").getAnnotation(GetMapping.class);
        assertTrue(List.of(statsCtrl.value()).contains(statsClient.value()[0]));
        assertEquals(ReturnStatsDto.class, InternalReturnsController.class.getMethod("getReturnStats").getReturnType());

        // 2. CommerceClient matches InternalReturnBasisController
        GetMapping basisMapping = CommerceClient.class.getMethod("getReturnBasis", String.class, String.class)
                .getAnnotation(GetMapping.class);
        assertEquals("/api/v1/internal/orders/{id}/return-basis", basisMapping.value()[0]);
        assertEquals(ReturnBasisDto.class,
                CommerceClient.class.getMethod("getReturnBasis", String.class, String.class).getReturnType());
        assertNotNull(DownstreamJwtSecurityAutoConfiguration.class);

        // 3. RefundCompletedListener consumes CommerceEvents envelope idempotently
        ReturnService returnService = mock(ReturnService.class);
        ProcessedEventRepository processedRepo = mock(ProcessedEventRepository.class);
        RefundCompletedListener listener = new RefundCompletedListener(returnService, processedRepo, objectMapper);

        when(processedRepo.tryAcquire("refund-completed:ret-55")).thenReturn(true).thenReturn(false);
        String wireJson = objectMapper.writeValueAsString(Map.of(
                "eventId", "evt-refund-55",
                "eventType", "REFUND_COMPLETED",
                "data", new RefundCompletedEvent("ref-55", "ord-55", "ret-55", "user-55", BigDecimal.valueOf(120000))
        ));

        listener.handleRefundCompleted(wireJson);
        listener.handleRefundCompleted(wireJson);
        verify(returnService, times(1)).markRefundedFromEvent("ret-55");

        // 4. AftersalesOutboxPublisher records canonical RETURN_RECEIVED envelope
        AftersalesOutboxEventRepository outboxRepo = mock(AftersalesOutboxEventRepository.class);
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, Object> kafkaTemplate = mock(KafkaTemplate.class);
        AftersalesOutboxPublisher publisher = new AftersalesOutboxPublisher(outboxRepo, kafkaTemplate, objectMapper);

        publisher.recordAftersalesEvent("ret-99", "RETURN_RECEIVED", new ReturnReceivedEvent(
                "ret-99", "ord-99", "user-99", "DEFECT", BigDecimal.valueOf(350000),
                List.of(new ReturnedLineItem("p-1", "L-Mặc định", 1, "DAMAGED"))));

        ArgumentCaptor<AftersalesOutboxEvent> captor = ArgumentCaptor.forClass(AftersalesOutboxEvent.class);
        verify(outboxRepo).save(captor.capture());
        String savedPayload = captor.getValue().getPayload();
        assertTrue(savedPayload.contains("\"RETURN_RECEIVED\""));
        assertTrue(savedPayload.contains("\"eventId\""));
        assertTrue(savedPayload.contains("\"ret-99\""));
    }

    @Test
    void aftersalesSchemaRemainsIsolatedFromIdentityAndCommerce() throws Exception {
        String yml = Files.readString(Path.of("src/main/resources/application.yml"));
        assertTrue(yml.contains("/holiday_aftersales?"));
        assertTrue(yml.contains("app:\n  internal:\n    key:") || yml.contains("app:\r\n  internal:\r\n    key:"));

        try (Stream<Path> files = Files.list(Path.of("src/main/resources/db/migration"))) {
            List<Path> migrations = files.filter(p -> p.toString().endsWith(".sql")).toList();
            assertFalse(migrations.isEmpty());
            for (Path migration : migrations) {
                String sql = Files.readString(migration).toLowerCase();
                assertFalse(sql.contains("holiday_identity."));
                assertFalse(sql.contains("holiday_commerce."));
                assertFalse(sql.contains("create table users"));
                assertFalse(sql.contains("create table orders"));
            }
        }
    }
}

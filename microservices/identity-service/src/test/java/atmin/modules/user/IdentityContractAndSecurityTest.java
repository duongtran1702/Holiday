package atmin.modules.user;

import atmin.common.exception.BadRequestException;
import atmin.core.security.internal.InternalApiProperties;
import atmin.core.security.internal.InternalApiSecurityAutoConfiguration;
import atmin.core.security.internal.InternalFeignSecurityAutoConfiguration;
import atmin.identity.client.MediaClient;
import atmin.identity.client.OrderClient;
import atmin.modules.auth.controller.AuthController;
import atmin.modules.auth.dto.AuthResponse;
import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import atmin.modules.user.controller.InternalStatsController;
import atmin.modules.user.controller.InternalUserController;
import atmin.modules.user.entity.User;
import atmin.modules.user.kafka.AuditLogConsumer;
import atmin.modules.user.repository.UserRepository;
import atmin.modules.user.service.AuditLogService;
import atmin.modules.user.service.UserServiceImpl;
import atmin.shared.client.user.IdentityStatsClient;
import atmin.shared.client.user.UserClient;
import feign.RequestTemplate;
import jakarta.persistence.Table;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class IdentityContractAndSecurityTest {

    @Test
    void internalApiKeyFilterEnforcesKeyAndFeignInterceptorAttachesIt() throws Exception {
        InternalApiProperties props = new InternalApiProperties();
        props.setKey("super-secret-internal-key");

        OncePerRequestFilter filter = new InternalApiSecurityAutoConfiguration()
                .internalApiKeyFilter(props)
                .getFilter();

        for (String path : List.of(
                "/api/v1/internal/users/1",
                "/api/v1/internal/.well-known/jwks.json",
                "/internal/stats/new-customers",
                "//internal/stats/new-customers")) {
            MockHttpServletRequest noKey = new MockHttpServletRequest("GET", path);
            MockHttpServletResponse noKeyRes = new MockHttpServletResponse();
            FilterChain blockedChain = mock(FilterChain.class);
            filter.doFilter(noKey, noKeyRes, blockedChain);
            assertEquals(403, noKeyRes.getStatus(), "Missing key must return 403 for " + path);
            verifyNoInteractions(blockedChain);

            MockHttpServletRequest wrongKey = new MockHttpServletRequest("GET", path);
            wrongKey.addHeader(InternalApiProperties.HEADER_NAME, "wrong-key");
            MockHttpServletResponse wrongKeyRes = new MockHttpServletResponse();
            filter.doFilter(wrongKey, wrongKeyRes, blockedChain);
            assertEquals(403, wrongKeyRes.getStatus(), "Wrong key must return 403 for " + path);

            MockHttpServletRequest ok = new MockHttpServletRequest("GET", path);
            ok.addHeader(InternalApiProperties.HEADER_NAME, "super-secret-internal-key");
            MockHttpServletResponse okRes = new MockHttpServletResponse();
            FilterChain allowedChain = mock(FilterChain.class);
            filter.doFilter(ok, okRes, allowedChain);
            verify(allowedChain).doFilter(ok, okRes);
        }

        // Verify Feign interceptor attaches the configured X-Internal-Key
        RequestTemplate template = new RequestTemplate();
        new InternalFeignSecurityAutoConfiguration().internalApiKeyFeignInterceptor(props).apply(template);
        assertEquals(List.of("super-secret-internal-key"),
                List.copyOf(template.headers().get(InternalApiProperties.HEADER_NAME)));
    }

    @Test
    void mediaClientAndInternalUserContractsAlign() throws Exception {
        // 1. MediaClient uses internal path and reads mediaUrl map matching commerce MediaController
        FeignClient mediaFeign = MediaClient.class.getAnnotation(FeignClient.class);
        assertEquals("/api/v1/internal/media", mediaFeign.path());
        Method uploadMethod = MediaClient.class.getMethod("uploadFile", org.springframework.web.multipart.MultipartFile.class);
        assertEquals(Map.class, uploadMethod.getReturnType());

        UserRepository userRepo = mock(UserRepository.class);
        MediaClient mediaClient = mock(MediaClient.class);
        UserServiceImpl userService = new UserServiceImpl(userRepo, mediaClient);

        User user = User.builder().id("u-1").email("a@holiday.com").fullName("An").build();
        when(userRepo.findByEmailAndDeletedAtIsNull("a@holiday.com")).thenReturn(Optional.of(user));
        MockMultipartFile file = new MockMultipartFile("file", "avatar.png", "image/png", new byte[]{1, 2, 3});
        when(mediaClient.uploadFile(file)).thenReturn(Map.of("mediaUrl", "https://cdn.holiday.test/avatar.png"));

        AuthResponse.UserInfo info = userService.uploadAvatar("a@holiday.com", file);
        assertEquals("https://cdn.holiday.test/avatar.png", info.getAvatarUrl());

        when(mediaClient.uploadFile(file)).thenReturn(Map.of());
        assertThrows(BadRequestException.class, () -> userService.uploadAvatar("a@holiday.com", file));

        // 2. OrderClient contract aligns with commerce InternalOrderController
        FeignClient orderFeign = OrderClient.class.getAnnotation(FeignClient.class);
        assertEquals("/api/v1/internal/orders", orderFeign.path());
        PostMapping countsMapping = OrderClient.class.getMethod("getOrderCountsByUserIds", List.class)
                .getAnnotation(PostMapping.class);
        assertArrayEquals(new String[]{"/counts"}, countsMapping.value());

        // 3. UserClient matches InternalUserController routes & UserInternalApi contract
        FeignClient userFeign = UserClient.class.getAnnotation(FeignClient.class);
        RequestMapping userControllerReq = InternalUserController.class.getAnnotation(RequestMapping.class);
        assertEquals(userControllerReq.value()[0], userFeign.path());
        for (Method apiMethod : UserInternalApi.class.getMethods()) {
            Method ctrlMethod = InternalUserController.class.getMethod(apiMethod.getName(), apiMethod.getParameterTypes());
            assertEquals(apiMethod.getReturnType(), ctrlMethod.getReturnType());
        }

        // 4. IdentityStatsClient aligns with InternalStatsController
        GetMapping statsClientMapping = IdentityStatsClient.class
                .getMethod("countNewCustomers", LocalDateTime.class, LocalDateTime.class)
                .getAnnotation(GetMapping.class);
        GetMapping statsCtrlMapping = InternalStatsController.class
                .getMethod("countNewCustomers", LocalDateTime.class, LocalDateTime.class)
                .getAnnotation(GetMapping.class);
        assertTrue(List.of(statsCtrlMapping.value()).contains(statsClientMapping.value()[0]));
    }

    @Test
    void auditLogConsumerAcceptsBothFlatAndWrappedAuditEvents() {
        AuditLogService auditLogService = mock(AuditLogService.class);
        AuditLogConsumer consumer = new AuditLogConsumer(auditLogService, new ObjectMapper());

        consumer.onAuditEvent("""
                {"eventId":"aud-1","sourceService":"aftersales-service","actorId":"admin@holiday.com","action":"RETURN_APPROVED","entityType":"RETURN_REQUEST","entityId":"ret-1","summary":"Approved return"}
                """);
        verify(auditLogService).recordExternalAudit(
                "aud-1", "aftersales-service", "admin@holiday.com",
                "RETURN_APPROVED", "RETURN_REQUEST", "ret-1", "Approved return", null);

        consumer.onAuditEvent("""
                {"eventId":"aud-2","eventType":"ORDER_CREATED","aggregateType":"ORDER","aggregateId":"ord-1","payload":{"sourceService":"commerce-service","actorId":"u-2","summary":"Created order","ip":"127.0.0.1"}}
                """);
        verify(auditLogService).recordExternalAudit(
                "aud-2", "commerce-service", "u-2",
                "ORDER_CREATED", "ORDER", "ord-1", "Created order", "127.0.0.1");
    }

    @Test
    void identitySchemaAndConfigRemainIsolatedToHolidayIdentity() throws Exception {
        String yml = Files.readString(Path.of("src/main/resources/application.yml"));
        assertTrue(yml.contains("/holiday_identity?"), "Datasource must target holiday_identity schema");
        assertTrue(yml.contains("app:\n  internal:\n    key:") || yml.contains("app:\r\n  internal:\r\n    key:"));

        String v1Sql = Files.readString(Path.of("src/main/resources/db/migration/V1__init_identity.sql"));
        assertFalse(v1Sql.contains("holiday_commerce."), "Identity migration must not reference holiday_commerce");
        assertFalse(v1Sql.contains("holiday_aftersales."), "Identity migration must not reference holiday_aftersales");
        assertFalse(v1Sql.toLowerCase().contains("create table catalog_"), "Commerce catalog tables belong in holiday_commerce");
        assertFalse(v1Sql.toLowerCase().contains("create table return_"), "Aftersales tables belong in holiday_aftersales");

        Table userTable = User.class.getAnnotation(Table.class);
        assertEquals("identity_users", userTable.name());
        assertEquals("", userTable.schema(), "JPA @Table must not hardcode cross-schema prefixes");
        assertNotNull(AuthController.class.getAnnotation(RequestMapping.class));
    }
}

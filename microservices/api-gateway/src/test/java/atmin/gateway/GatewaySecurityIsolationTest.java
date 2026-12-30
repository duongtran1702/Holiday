package atmin.gateway;

import atmin.core.security.jwt.JwtProperties;
import atmin.core.security.jwt.JwtTokenVerifier;
import atmin.gateway.filter.GatewayAuthFilter;
import atmin.gateway.filter.GatewayErrorWriter;
import atmin.gateway.filter.GatewayTracingFilter;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GatewaySecurityIsolationTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final GatewayErrorWriter errorWriter = new GatewayErrorWriter(objectMapper);

    @Test
    void tracingFilterBlocksAllInternalVariantsWith403AndSetsRequestId() {
        GatewayTracingFilter filter = new GatewayTracingFilter(errorWriter);
        List<String> internalPaths = List.of(
                "/internal",
                "/internal/stats/returns",
                "/api/v1/internal",
                "/api/v1/internal/users/u-1",
                "/api/v1/internal/.well-known/jwks.json",
                "http://localhost:8080//internal/stats/new-customers",
                "/api/v1//internal/users/1",
                "/public/../internal/stats/returns",
                "/API/V1/INTERNAL/orders/counts"
        );

        for (String path : internalPaths) {
            MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get(path).build());
            AtomicBoolean invoked = new AtomicBoolean(false);
            WebFilterChain chain = ex -> {
                invoked.set(true);
                return Mono.empty();
            };

            filter.filter(exchange, chain).block();

            assertFalse(invoked.get(), "Downstream chain must never run for " + path);
            assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode(), "Expected 403 for " + path);
            assertNotNull(exchange.getResponse().getHeaders().getFirst(GatewayTracingFilter.REQUEST_ID_HEADER));
            String body = exchange.getResponse().getBodyAsString().block();
            assertNotNull(body);
            assertTrue(body.contains("\"FORBIDDEN\""), "Expected FORBIDDEN error code for " + path);
        }
    }

    @Test
    void authFilterAllowsGuestBrowseAndRejectsRevokedOrLockedRs256Tokens() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();

        JwtProperties props = new JwtProperties();
        props.setPublicKey(Base64.getEncoder().encodeToString(kp.getPublic().getEncoded()));
        JwtTokenVerifier verifier = new JwtTokenVerifier(props);

        ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
        GatewayAuthFilter authFilter = new GatewayAuthFilter(verifier, redis, errorWriter);

        String token = Jwts.builder()
                .header().keyId("gateway-kid-1").and()
                .id(UUID.randomUUID().toString())
                .subject("customer@holiday.com")
                .claim("uid", "user-1")
                .claim("type", "access_token")
                .claim("roles", List.of("CUSTOMER"))
                .issuedAt(new Date())
                .expiration(Date.from(Instant.now().plusSeconds(300)))
                .signWith(kp.getPrivate())
                .compact();

        // 1. Guest browse public catalog succeeds without Authorization header
        MockServerWebExchange publicExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/products").build());
        AtomicBoolean publicChainCalled = new AtomicBoolean(false);
        GatewayFilterChain publicChain = ex -> {
            publicChainCalled.set(true);
            return Mono.empty();
        };
        authFilter.filter(publicExchange, publicChain).block();
        assertTrue(publicChainCalled.get());

        // 2. Protected route without token -> 401
        MockServerWebExchange unauthExchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/orders").build());
        authFilter.filter(unauthExchange, ex -> Mono.empty()).block();
        assertEquals(HttpStatus.UNAUTHORIZED, unauthExchange.getResponse().getStatusCode());

        // 3. Blacklisted token -> 401
        when(redis.hasKey("blacklist:token:" + token)).thenReturn(Mono.just(true));
        MockServerWebExchange revokedExchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .build());
        authFilter.filter(revokedExchange, ex -> Mono.empty()).block();
        assertEquals(HttpStatus.UNAUTHORIZED, revokedExchange.getResponse().getStatusCode());

        // 4. Locked user -> 403 ACCOUNT_LOCKED
        when(redis.hasKey("blacklist:token:" + token)).thenReturn(Mono.just(false));
        when(redis.hasKey("locked_user:user-1")).thenReturn(Mono.just(true));
        MockServerWebExchange lockedExchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .build());
        authFilter.filter(lockedExchange, ex -> Mono.empty()).block();
        assertEquals(HttpStatus.FORBIDDEN, lockedExchange.getResponse().getStatusCode());
        assertTrue(lockedExchange.getResponse().getBodyAsString().block().contains("ACCOUNT_LOCKED"));

        // 5. Valid clean token -> forwarded downstream
        when(redis.hasKey("locked_user:user-1")).thenReturn(Mono.just(false));
        when(redis.hasKey("locked_user:customer@holiday.com")).thenReturn(Mono.just(false));
        MockServerWebExchange okExchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .build());
        AtomicBoolean forwarded = new AtomicBoolean(false);
        authFilter.filter(okExchange, ex -> {
            forwarded.set(true);
            return Mono.empty();
        }).block();
        assertTrue(forwarded.get());

        // 6. Redis unavailable -> fail-closed 503
        when(redis.hasKey("blacklist:token:" + token)).thenReturn(Mono.error(new RuntimeException("Redis down")));
        MockServerWebExchange redisDownExchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .build());
        authFilter.filter(redisDownExchange, ex -> Mono.empty()).block();
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, redisDownExchange.getResponse().getStatusCode());
    }
}

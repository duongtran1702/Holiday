package atmin.gateway.filter;

import atmin.core.security.jwt.JwtTokenVerifier;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Set;

/**
 * Verifies JWT signature (RS256 JWKS/public key or HS256), Redis token blacklist,
 * and immediate account lock keys (locked_user:<userId>) before forwarding intact JWT downstream.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class GatewayAuthFilter implements GlobalFilter, Ordered {

    private static final String BLACKLIST_PREFIX = "blacklist:token:";
    private static final String LOCKED_USER_PREFIX = "locked_user:";

    private static final Set<String> PUBLIC_EXACT_PATHS = Set.of(
            "/api/v1/auth/register",
            "/api/v1/auth/verify-email",
            "/api/v1/auth/resend-verification",
            "/api/v1/auth/login",
            "/api/v1/auth/google",
            "/api/v1/auth/verify-2fa",
            "/api/v1/auth/refresh",
            "/api/v1/auth/forgot-password",
            "/api/v1/auth/reset-password",
            "/api/v1/payment/webhook",
            "/api/v1/payments/webhook",
            "/actuator/health",
            "/actuator/info"
    );

    private final JwtTokenVerifier jwtTokenVerifier;
    private final ReactiveStringRedisTemplate redisTemplate;
    private final GatewayErrorWriter errorWriter;

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        HttpMethod method = exchange.getRequest().getMethod();
        String path = exchange.getRequest().getURI().getPath();

        if (HttpMethod.OPTIONS.equals(method) || isPublicRoute(method, path)) {
            return chain.filter(exchange);
        }

        String authHeader = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return errorWriter.writeError(
                    exchange,
                    HttpStatus.UNAUTHORIZED,
                    "UNAUTHORIZED",
                    "Vui lòng đăng nhập để tiếp tục");
        }

        String token = authHeader.substring(7).trim();
        Claims claims;
        try {
            claims = jwtTokenVerifier.validateAndExtractClaims(token);
        } catch (Exception ex) {
            return errorWriter.writeError(
                    exchange,
                    HttpStatus.UNAUTHORIZED,
                    "UNAUTHORIZED",
                    "Phiên đăng nhập không hợp lệ hoặc đã hết hạn");
        }

        String subject = claims.getSubject();
        String uid = claims.get("uid", String.class);

        return redisTemplate.hasKey(BLACKLIST_PREFIX + token)
                .flatMap(blacklisted -> {
                    if (Boolean.TRUE.equals(blacklisted)) {
                        return errorWriter.writeError(
                                exchange,
                                HttpStatus.UNAUTHORIZED,
                                "UNAUTHORIZED",
                                "Token đã bị thu hồi");
                    }
                    return checkUserLocked(uid, subject)
                            .flatMap(locked -> {
                                if (Boolean.TRUE.equals(locked)) {
                                    return errorWriter.writeError(
                                            exchange,
                                            HttpStatus.FORBIDDEN,
                                            "ACCOUNT_LOCKED",
                                            "Tài khoản đã bị khóa");
                                }
                                return chain.filter(exchange);
                            });
                })
                .onErrorResume(ex -> {
                    log.error("[GatewayAuth] Redis unavailable during token check: {}", ex.getMessage());
                    return errorWriter.writeError(
                            exchange,
                            HttpStatus.SERVICE_UNAVAILABLE,
                            "SERVICE_UNAVAILABLE",
                            "Dịch vụ xác thực tạm thời gián đoạn");
                });
    }

    private Mono<Boolean> checkUserLocked(String uid, String subject) {
        Mono<Boolean> uidCheck = (uid != null && !uid.isBlank())
                ? redisTemplate.hasKey(LOCKED_USER_PREFIX + uid)
                : Mono.just(false);
        Mono<Boolean> subCheck = (subject != null && !subject.isBlank() && !subject.equals(uid))
                ? redisTemplate.hasKey(LOCKED_USER_PREFIX + subject)
                : Mono.just(false);

        return uidCheck.flatMap(locked -> Boolean.TRUE.equals(locked) ? Mono.just(true) : subCheck);
    }

    private static boolean isPublicRoute(HttpMethod method, String path) {
        if (path == null) {
            return false;
        }
        if (path.equals("/ws-chat") || path.startsWith("/ws-chat/") || PUBLIC_EXACT_PATHS.contains(path)) {
            return true;
        }
        if (HttpMethod.GET.equals(method)) {
            return path.startsWith("/api/v1/products/")
                    || path.equals("/api/v1/products")
                    || path.startsWith("/api/v1/categories/")
                    || path.equals("/api/v1/categories")
                    || path.startsWith("/api/v1/brands/")
                    || path.equals("/api/v1/brands");
        }
        return false;
    }
}

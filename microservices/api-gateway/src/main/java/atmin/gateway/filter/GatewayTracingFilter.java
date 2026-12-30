package atmin.gateway.filter;

import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * WebFilter chạy sớm nhất cho mọi HTTP request: gắn/chuyển tiếp X-Request-Id, giữ traceparent
 * và chặn hoàn toàn truy cập từ bên ngoài tới /api/v1/internal/** hoặc /internal/**.
 */
@Component
@RequiredArgsConstructor
public class GatewayTracingFilter implements WebFilter, Ordered {

    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    public static final String TRACEPARENT_HEADER = "traceparent";

    private final GatewayErrorWriter errorWriter;

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String requestId = exchange.getRequest().getHeaders().getFirst(REQUEST_ID_HEADER);
        if (requestId == null || requestId.isBlank()) {
            requestId = UUID.randomUUID().toString();
        }
        final String finalRequestId = requestId;
        String traceparent = exchange.getRequest().getHeaders().getFirst(TRACEPARENT_HEADER);

        ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.set(REQUEST_ID_HEADER, finalRequestId);
                    if (traceparent != null && !traceparent.isBlank()) {
                        headers.set(TRACEPARENT_HEADER, traceparent);
                    }
                })
                .build();

        ServerWebExchange mutatedExchange = exchange.mutate().request(mutatedRequest).build();
        mutatedExchange.getResponse().getHeaders().set(REQUEST_ID_HEADER, finalRequestId);

        String rawPath = mutatedExchange.getRequest().getURI().getRawPath();
        String normalizedUriPath = mutatedExchange.getRequest().getURI().normalize().getPath();
        if (isInternalPath(rawPath) || isInternalPath(normalizedUriPath)) {
            return errorWriter.writeError(
                    mutatedExchange,
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Internal endpoints are not accessible via API Gateway");
        }

        return chain.filter(mutatedExchange);
    }

    private static boolean isInternalPath(String path) {
        if (path == null) {
            return false;
        }
        String normalized = path.replaceAll("/+", "/").toLowerCase();
        return normalized.equals("/api/v1/internal")
                || normalized.startsWith("/api/v1/internal/")
                || normalized.equals("/internal")
                || normalized.startsWith("/internal/");
    }
}

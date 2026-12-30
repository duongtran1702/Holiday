package atmin.core.security.internal;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Protects internal service-to-service endpoints (/api/v1/internal/**, /internal/**)
 * using a shared X-Internal-Key header.
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(OncePerRequestFilter.class)
@EnableConfigurationProperties(InternalApiProperties.class)
public class InternalApiSecurityAutoConfiguration {

    @Bean
    @ConditionalOnProperty(prefix = "app.internal", name = "enforce", havingValue = "true", matchIfMissing = true)
    public FilterRegistrationBean<OncePerRequestFilter> internalApiKeyFilter(InternalApiProperties properties) {
        OncePerRequestFilter filter = new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(
                    HttpServletRequest request,
                    HttpServletResponse response,
                    FilterChain filterChain) throws ServletException, IOException {
                String path = request.getRequestURI();
                if (isInternalPath(path)) {
                    String provided = request.getHeader(InternalApiProperties.HEADER_NAME);
                    String expected = properties.getKey();
                    if (provided == null || expected == null || !constantTimeEquals(provided, expected)) {
                        response.setStatus(HttpStatus.FORBIDDEN.value());
                        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                        response.getWriter().write(
                                "{\"status\":403,\"error\":\"Forbidden\",\"code\":\"FORBIDDEN\","
                                        + "\"message\":\"Invalid or missing internal access key\","
                                        + "\"path\":\"" + path.replace("\"", "") + "\"}");
                        return;
                    }
                }
                filterChain.doFilter(request, response);
            }
        };

        FilterRegistrationBean<OncePerRequestFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
        return registration;
    }

    private static boolean isInternalPath(String path) {
        if (path == null) {
            return false;
        }
        String normalized = path.replaceAll("/+", "/");
        return normalized.equals("/api/v1/internal")
                || normalized.startsWith("/api/v1/internal/")
                || normalized.equals("/internal")
                || normalized.startsWith("/internal/");
    }

    private static boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8));
    }
}

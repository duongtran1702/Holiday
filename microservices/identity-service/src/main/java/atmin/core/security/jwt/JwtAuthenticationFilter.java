package atmin.core.security.jwt;

import atmin.common.response.ApiErrorResponse;
import atmin.modules.auth.repository.TokenBlacklistRepository;
import atmin.modules.user.repository.UserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.slf4j.MDC;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String LOCKED_USER_PREFIX = "locked_user:";
    private static final Set<String> PUBLIC_AUTH_PATHS = Set.of(
            "/api/v1/auth/login",
            "/api/v1/auth/register",
            "/api/v1/auth/refresh",
            "/api/v1/auth/google",
            "/api/v1/auth/verify-2fa",
            "/api/v1/auth/verify-email",
            "/api/v1/auth/resend-verification",
            "/api/v1/auth/forgot-password",
            "/api/v1/auth/reset-password"
    );

    private final JwtProvider jwtProvider;
    private final ObjectMapper objectMapper;
    private final TokenBlacklistRepository tokenBlacklistRepository;
    private final UserRepository userRepository;
    private final StringRedisTemplate stringRedisTemplate;

    @Override
    protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
        return PUBLIC_AUTH_PATHS.contains(request.getRequestURI());
    }

    @Override
    @SuppressWarnings("unchecked")
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws IOException, ServletException {
        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7);
            if (tokenBlacklistRepository.existsByToken(token)) {
                writeJsonError(response, request, HttpStatus.FORBIDDEN, "Access Denied: Token is blacklisted");
                return;
            }
            try {
                Claims claims = jwtProvider.validateAndExtractClaims(token);
                String username = claims.getSubject();
                String uid = claims.get("uid", String.class);

                if ((uid != null && !uid.isBlank() && Boolean.TRUE.equals(stringRedisTemplate.hasKey(LOCKED_USER_PREFIX + uid)))
                        || (username != null && Boolean.TRUE.equals(stringRedisTemplate.hasKey(LOCKED_USER_PREFIX + username)))) {
                    writeJsonError(response, request, HttpStatus.FORBIDDEN, "Tài khoản đã bị khóa");
                    return;
                }

                MDC.put("username", username);

                LocalDateTime passwordChangedAt = userRepository.findPasswordChangedAtByUsername(username).orElse(null);
                if (passwordChangedAt != null) {
                    Date issuedAtDate = claims.getIssuedAt();
                    if (issuedAtDate != null) {
                        LocalDateTime issuedAt = LocalDateTime.ofInstant(issuedAtDate.toInstant(), ZoneId.systemDefault());
                        if (issuedAt.isBefore(passwordChangedAt)) {
                            throw new JwtException("Token has been invalidated due to password change");
                        }
                    }
                }

                List<String> roles = claims.get("roles", List.class);
                List<String> permissions = claims.get("permissions", List.class);
                List<GrantedAuthority> authorities = JwtAuthorityMapper.map(roles, permissions);

                if (username != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                    UsernamePasswordAuthenticationToken auth =
                            new UsernamePasswordAuthenticationToken(username, null, authorities);
                    SecurityContextHolder.getContext().setAuthentication(auth);
                }

            } catch (JwtException e) {
                logger.warn("JWT validation failed: " + e.getMessage());
                writeJsonError(response, request, HttpStatus.UNAUTHORIZED, e.getMessage());
                return;
            }
        }
        filterChain.doFilter(request, response);
    }

    private void writeJsonError(HttpServletResponse response,
                                HttpServletRequest request,
                                HttpStatus status,
                                String message) throws IOException {
        ApiErrorResponse errorResponse = ApiErrorResponse.builder()
                .timestamp(LocalDateTime.now())
                .status(status.value())
                .error(status.getReasonPhrase())
                .message(message)
                .path(request.getRequestURI())
                .build();

        response.setStatus(status.value());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(errorResponse));
    }
}

package atmin.core.security;

import atmin.core.security.jwt.JwtAuthorityMapper;
import atmin.core.security.jwt.JwtTokenVerifier;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private static final String BLACKLIST_PREFIX = "blacklist:token:";
    private static final String LOCKED_USER_PREFIX = "locked_user:";

    private final JwtTokenVerifier jwtTokenVerifier;
    private final StringRedisTemplate redisTemplate;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        OncePerRequestFilter jwtFilter = new OncePerRequestFilter() {
            @Override
            @SuppressWarnings("unchecked")
            protected void doFilterInternal(
                    HttpServletRequest request,
                    HttpServletResponse response,
                    FilterChain filterChain) throws ServletException, IOException {
                String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
                if (authHeader != null && authHeader.startsWith("Bearer ")) {
                    String token = authHeader.substring(7);
                    try {
                        if (Boolean.TRUE.equals(redisTemplate.hasKey(BLACKLIST_PREFIX + token))) {
                            SecurityContextHolder.clearContext();
                        } else {
                            Claims claims = jwtTokenVerifier.validateAndExtractClaims(token);
                            String username = claims.getSubject();
                            String uid = claims.get("uid", String.class);
                            if (isUserLocked(uid, username)) {
                                SecurityContextHolder.clearContext();
                            } else {
                                List<String> roles = claims.get("roles", List.class);
                                List<String> permissions = claims.get("permissions", List.class);
                                List<GrantedAuthority> authorities = JwtAuthorityMapper.map(roles, permissions);
                                UsernamePasswordAuthenticationToken auth =
                                        new UsernamePasswordAuthenticationToken(username, null, authorities);
                                auth.setDetails(uid);
                                SecurityContextHolder.getContext().setAuthentication(auth);
                            }
                        }
                    } catch (Exception ignored) {
                        SecurityContextHolder.clearContext();
                    }
                }
                filterChain.doFilter(request, response);
            }
        };

        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/ws-chat/**", "/api/v1/internal/**", "/internal/**", "/actuator/**", "/error").permitAll()
                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private boolean isUserLocked(String uid, String subject) {
        if (uid != null && !uid.isBlank() && Boolean.TRUE.equals(redisTemplate.hasKey(LOCKED_USER_PREFIX + uid))) {
            return true;
        }
        return subject != null && !subject.isBlank()
                && Boolean.TRUE.equals(redisTemplate.hasKey(LOCKED_USER_PREFIX + subject));
    }
}

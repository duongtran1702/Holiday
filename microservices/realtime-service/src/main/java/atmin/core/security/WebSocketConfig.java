package atmin.core.security;

import atmin.core.security.jwt.JwtAuthorityMapper;
import atmin.core.security.jwt.JwtTokenVerifier;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

import java.util.List;

@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
@Order(Ordered.HIGHEST_PRECEDENCE + 99)
@Slf4j
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private static final String BLACKLIST_PREFIX = "blacklist:token:";
    private static final String LOCKED_USER_PREFIX = "locked_user:";

    private final JwtTokenVerifier jwtTokenVerifier;
    private final StringRedisTemplate redisTemplate;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws-chat")
                .setAllowedOriginPatterns(frontendUrl, "http://localhost:*")
                .withSockJS();
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
        registry.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            @SuppressWarnings("unchecked")
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);

                if (accessor != null && StompCommand.CONNECT.equals(accessor.getCommand())) {
                    String authHeader = accessor.getFirstNativeHeader("Authorization");

                    if (authHeader != null && authHeader.startsWith("Bearer ")) {
                        String token = authHeader.substring(7).trim();
                        if (Boolean.TRUE.equals(redisTemplate.hasKey(BLACKLIST_PREFIX + token))) {
                            throw new IllegalArgumentException("Token đã bị thu hồi");
                        }
                        try {
                            Claims claims = jwtTokenVerifier.validateAndExtractClaims(token);
                            String username = claims.getSubject();
                            String uid = claims.get("uid", String.class);
                            if ((uid != null && !uid.isBlank() && Boolean.TRUE.equals(redisTemplate.hasKey(LOCKED_USER_PREFIX + uid)))
                                    || (username != null && Boolean.TRUE.equals(redisTemplate.hasKey(LOCKED_USER_PREFIX + username)))) {
                                throw new IllegalArgumentException("Tài khoản đã bị khóa");
                            }
                            List<String> roles = claims.get("roles", List.class);
                            List<String> permissions = claims.get("permissions", List.class);

                            List<GrantedAuthority> authorities = JwtAuthorityMapper.map(roles, permissions);

                            UsernamePasswordAuthenticationToken authentication =
                                    new UsernamePasswordAuthenticationToken(username, null, authorities);
                            authentication.setDetails(uid);

                            accessor.setUser(authentication);
                        } catch (Exception e) {
                            log.error("WebSocket auth error: {}", e.getMessage());
                            throw new IllegalArgumentException("Xác thực WebSocket thất bại");
                        }
                    }
                }
                return message;
            }
        });
    }
}

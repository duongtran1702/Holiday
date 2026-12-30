package atmin.realtime.redis;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@Slf4j
public class RedisNotificationPublisher {

    public static final String SSE_CHANNEL = "holiday:notifications:sse";

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    public void publish(RedisNotificationPayload payload) {
        try {
            stringRedisTemplate.convertAndSend(SSE_CHANNEL, objectMapper.writeValueAsString(payload));
        } catch (Exception e) {
            log.error("Lỗi khi publish notification lên Redis channel {}: {}", SSE_CHANNEL, e.getMessage());
        }
    }
}

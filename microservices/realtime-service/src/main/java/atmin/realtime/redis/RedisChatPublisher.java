package atmin.realtime.redis;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@Slf4j
public class RedisChatPublisher {

    public static final String CHAT_CHANNEL = "holiday:chat:messages";

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    public void publish(String destination, Object payload) {
        try {
            RedisMessagePayload message = new RedisMessagePayload(destination, payload);
            stringRedisTemplate.convertAndSend(CHAT_CHANNEL, objectMapper.writeValueAsString(message));
        } catch (Exception e) {
            log.error("Lỗi khi publish message lên Redis channel {}: {}", CHAT_CHANNEL, e.getMessage());
        }
    }
}

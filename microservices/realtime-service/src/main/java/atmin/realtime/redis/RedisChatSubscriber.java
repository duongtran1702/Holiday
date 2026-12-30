package atmin.realtime.redis;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@Slf4j
public class RedisChatSubscriber implements MessageListener {

    private final SimpMessagingTemplate messagingTemplate;
    private final ObjectMapper objectMapper;

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            RedisMessagePayload payload = objectMapper.readValue(message.getBody(), RedisMessagePayload.class);
            if (payload != null && payload.destination() != null) {
                messagingTemplate.convertAndSend(payload.destination(), payload.payload());
            }
        } catch (Exception e) {
            log.error("Lỗi khi xử lý message từ Redis Pub/Sub: {}", e.getMessage());
        }
    }
}

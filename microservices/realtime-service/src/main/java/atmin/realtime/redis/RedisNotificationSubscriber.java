package atmin.realtime.redis;

import atmin.modules.notification.sse.SseNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@Slf4j
public class RedisNotificationSubscriber implements MessageListener {

    private final SseNotificationService sseNotificationService;
    private final ObjectMapper objectMapper;

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            RedisNotificationPayload payload = objectMapper.readValue(message.getBody(), RedisNotificationPayload.class);
            if (payload != null) {
                if (payload.targetUserId() != null && !payload.targetUserId().isBlank()) {
                    sseNotificationService.sendToUser(
                            payload.targetUserId(), payload.sseEventId(), payload.notification());
                }
                if (payload.targetRole() == null
                        || "ADMIN".equalsIgnoreCase(payload.targetRole())
                        || "ALL".equalsIgnoreCase(payload.targetRole())) {
                    sseNotificationService.sendToAdmin(payload.sseEventId(), payload.notification());
                }
            }
        } catch (Exception e) {
            log.error("Lỗi khi xử lý SSE notification từ Redis Pub/Sub: {}", e.getMessage());
        }
    }
}

package atmin.modules.notification.sse;

import atmin.modules.notification.dto.NotificationResponse;
import atmin.realtime.redis.RedisChatSubscriber;
import atmin.realtime.redis.RedisMessagePayload;
import atmin.realtime.redis.RedisNotificationPayload;
import atmin.realtime.redis.RedisNotificationSubscriber;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.DefaultMessage;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SseAndRedisPubSubTest {

    @Test
    void deliversChatAndNotificationPayloadsViaRealObjectMapper() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();

        SimpMessagingTemplate messagingTemplate = mock(SimpMessagingTemplate.class);
        RedisChatSubscriber chatSubscriber = new RedisChatSubscriber(messagingTemplate, objectMapper);
        byte[] chatBytes = objectMapper.writeValueAsBytes(
                new RedisMessagePayload("/topic/conversation/1", Map.of("content", "hi")));
        chatSubscriber.onMessage(new DefaultMessage("holiday:chat:messages".getBytes(), chatBytes), null);
        verify(messagingTemplate).convertAndSend(eq("/topic/conversation/1"), any(Object.class));

        SseNotificationService sseService = new SseNotificationService();
        NotificationResponse missed = NotificationResponse.builder()
                .id("n-1")
                .type("ORDER_CREATED")
                .targetRole("ADMIN")
                .targetUserId("u-1")
                .title("Test")
                .message("Missed")
                .createdAt(LocalDateTime.now())
                .build();

        SseEmitter emitter = sseService.subscribe("u-1", true, List.of(missed));
        assertNotNull(emitter);
        sseService.sendHeartbeat();

        RedisNotificationSubscriber subscriber = new RedisNotificationSubscriber(sseService, objectMapper);
        byte[] notifBytes = objectMapper.writeValueAsBytes(
                new RedisNotificationPayload("u-1", "ADMIN", "12345:n-2", missed));
        assertDoesNotThrow(() -> subscriber.onMessage(
                new DefaultMessage("holiday:notifications:sse".getBytes(), notifBytes), null));
    }
}

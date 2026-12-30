package atmin.modules.chat.controller;

import atmin.shared.client.user.UserClient;
import atmin.realtime.redis.RedisChatPublisher;
import atmin.modules.chat.config.ChatSecuritySupport;
import atmin.modules.chat.dto.MessageRequest;
import atmin.modules.chat.service.ChatService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Controller;

import java.security.Principal;

@Controller
@RequiredArgsConstructor
@Slf4j
public class ChatWebSocketController {

    private final ChatService chatService;
    private final UserClient userClient;
    private final RedisChatPublisher redisChatPublisher;

    @MessageMapping("/chat.send")
    public void sendMessage(@Payload MessageRequest request, Principal principal) {
        if (principal == null) return;
        try {
            String senderId = ChatSecuritySupport.resolveUserId(principal, userClient);
            chatService.processMessage(request, senderId, ChatSecuritySupport.hasSupportAccess(principal));
        } catch (Exception e) {
            log.error("Error processing websocket send for {}: {}", principal.getName(), e.getMessage());
        }
    }

    @MessageMapping("/chat.typing")
    public void sendTyping(@Payload MessageRequest request, Principal principal) {
        if (principal == null) return;
        try {
            String userId = ChatSecuritySupport.resolveUserId(principal, userClient);
            chatService.validateConversationAccess(
                    request.getConversationId(), userId, ChatSecuritySupport.hasSupportAccess(principal));
            redisChatPublisher.publish("/topic/conversation/" + request.getConversationId() + "/typing", userId);
        } catch (Exception e) {
            log.error("Error processing websocket typing for {}: {}", principal.getName(), e.getMessage());
        }
    }
}

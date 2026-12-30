package atmin.modules.chat.service;

import atmin.modules.ai.api.AiAssistantApi;
import atmin.modules.ai.api.AiChatContextRequest;
import atmin.modules.ai.config.AiProperties;
import atmin.modules.chat.dto.AttachedOrderDTO;
import atmin.modules.chat.dto.MessageRequest;
import atmin.modules.chat.entity.ChatMessage;
import atmin.modules.chat.entity.Conversation;
import atmin.modules.chat.repository.ChatMessageRepository;
import atmin.modules.chat.repository.ConversationRepository;
import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import atmin.realtime.redis.RedisChatPublisher;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
@Slf4j
public class AiReplyCoordinator {

    private final ConversationRepository conversationRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final ChatService chatService;
    private final AiAssistantApi aiAssistantApi;
    private final AiProperties aiProperties;
    private final UserInternalApi userInternalApi;
    private final RedisChatPublisher redisChatPublisher;

    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);
    private final Map<String, ScheduledFuture<?>> pendingReplies = new ConcurrentHashMap<>();
    private final Map<String, String> latestTriggerMessageId = new ConcurrentHashMap<>();

    @EventListener
    public void onCustomerMessage(ChatActivityEvents.CustomerMessageSent event) {
        if (!aiProperties.isEnabled() || event == null || event.conversationId() == null) {
            return;
        }
        String convId = event.conversationId();
        latestTriggerMessageId.put(convId, event.messageId());
        ScheduledFuture<?> previous = pendingReplies.remove(convId);
        if (previous != null) {
            previous.cancel(false);
        }
        long delaySeconds = Math.max(1L, aiProperties.getReplyDelaySeconds());
        ScheduledFuture<?> next = scheduler.schedule(
                () -> executeAutoReplyIfUnanswered(convId, event.messageId()),
                delaySeconds,
                TimeUnit.SECONDS
        );
        pendingReplies.put(convId, next);
    }

    @EventListener
    public void onStaffReplied(ChatActivityEvents.StaffReplied event) {
        if (event == null || event.conversationId() == null) {
            return;
        }
        cancelPending(event.conversationId());
    }

    public void cancelPending(String conversationId) {
        latestTriggerMessageId.remove(conversationId);
        ScheduledFuture<?> pending = pendingReplies.remove(conversationId);
        if (pending != null) {
            pending.cancel(false);
        }
    }

    void executeAutoReplyIfUnanswered(String conversationId, String expectedMessageId) {
        pendingReplies.remove(conversationId);
        String latestExpected = latestTriggerMessageId.get(conversationId);
        if (latestExpected != null && !latestExpected.equals(expectedMessageId)) {
            return;
        }
        try {
            Conversation conv = conversationRepository.findById(conversationId).orElse(null);
            if (conv == null || !conv.isAiEnabled()) {
                return;
            }
            List<ChatMessage> recentDesc = chatMessageRepository.findByConversationIdOrderByCreatedAtDesc(
                    conversationId, PageRequest.of(0, 12));
            if (recentDesc.isEmpty()) {
                return;
            }
            ChatMessage newest = recentDesc.getFirst();
            // Nếu nhân viên hoặc AI đã trả lời trong thời gian chờ 15s thì AI không chen ngang
            if (!conv.getCustomerId().equals(newest.getSenderId())) {
                return;
            }
            if (expectedMessageId != null && !expectedMessageId.equals(newest.getId())) {
                return;
            }

            redisChatPublisher.publish("/topic/conversation/" + conversationId + "/typing", AiAssistantApi.AI_SENDER_ID);

            List<ChatMessage> chronological = new ArrayList<>(recentDesc);
            Collections.reverse(chronological);

            AiChatContextRequest contextRequest = AiChatContextRequest.builder()
                    .conversationId(conversationId)
                    .customerName(resolveCustomerName(conv))
                    .messages(chronological.stream().map(this::toChatTurn).toList())
                    .build();

            String replyText = aiAssistantApi.generateChatReply(contextRequest);
            if (replyText == null || replyText.isBlank()) {
                return;
            }

            MessageRequest aiMsg = new MessageRequest();
            aiMsg.setConversationId(conversationId);
            aiMsg.setContent(replyText);
            aiMsg.setContentType("TEXT");
            chatService.processMessage(aiMsg, AiAssistantApi.AI_SENDER_ID, true);
        } catch (Exception ex) {
            log.warn("[AI Chat] Tự động phản hồi thất bại cho hội thoại {}: {}", conversationId, ex.getMessage());
        }
    }

    private AiChatContextRequest.ChatTurn toChatTurn(ChatMessage msg) {
        boolean fromAssistant = AiAssistantApi.AI_SENDER_ID.equals(msg.getSenderId()) || "bot".equals(msg.getSenderId());
        AttachedOrderDTO order = msg.getAttachedOrder();
        AiChatContextRequest.OrderContext orderContext = null;
        if (order != null) {
            orderContext = AiChatContextRequest.OrderContext.builder()
                    .orderId(order.getOrderId())
                    .orderCode(order.getOrderCode())
                    .status(order.getStatus())
                    .paymentStatus(order.getPaymentStatus())
                    .paymentMethod(order.getPaymentMethod())
                    .totalAmount(order.getTotalAmount())
                    .items(order.getItems() == null ? List.of() : order.getItems().stream()
                            .map(i -> AiChatContextRequest.OrderItemContext.builder()
                                    .productName(i.getProductName())
                                    .selectedSize(i.getSelectedSize())
                                    .quantity(i.getQuantity())
                                    .build())
                            .toList())
                    .build();
        }
        return AiChatContextRequest.ChatTurn.builder()
                .fromAssistant(fromAssistant)
                .senderName(msg.getSenderName())
                .content(msg.getContent())
                .contentType(msg.getContentType())
                .mediaUrl(msg.getMediaUrl())
                .order(orderContext)
                .build();
    }

    private String resolveCustomerName(Conversation conv) {
        try {
            UserDto customer = userInternalApi.getUserById(conv.getCustomerId());
            if (customer != null && customer.getFullName() != null) {
                return customer.getFullName();
            }
        } catch (Exception ignored) {
        }
        return conv.getName();
    }

    @PreDestroy
    public void shutdown() {
        scheduler.shutdownNow();
    }
}

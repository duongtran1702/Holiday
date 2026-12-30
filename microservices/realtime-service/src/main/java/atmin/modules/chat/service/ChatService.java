package atmin.modules.chat.service;

import atmin.realtime.redis.RedisChatPublisher;
import atmin.common.exception.ResourceNotFoundException;
import atmin.modules.ai.api.AiAssistantApi;
import atmin.modules.chat.dto.AttachedOrderDTO;
import atmin.modules.chat.dto.ConversationDTO;
import atmin.modules.chat.dto.MessageDTO;
import atmin.modules.chat.dto.MessageRequest;
import atmin.modules.chat.entity.ChatMessage;
import atmin.modules.chat.entity.Conversation;
import atmin.modules.chat.repository.ChatMessageRepository;
import atmin.modules.chat.repository.ConversationRepository;
import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationResults;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ChatService {

    private static final String CHAT_RATE_PREFIX = "rate:chat:";
    private static final long CHAT_RATE_LIMIT = 10L;
    private static final Duration CHAT_RATE_WINDOW = Duration.ofSeconds(10);
    public static final long CHAT_RETENTION_DAYS = 3L;

    private final ConversationRepository conversationRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final MongoTemplate mongoTemplate;
    private final UserInternalApi userInternalApi;
    private final RedisChatPublisher redisChatPublisher;
    private final StringRedisTemplate stringRedisTemplate;
    private final ApplicationEventPublisher eventPublisher;

    public ConversationDTO startOrGetConversation(String customerId) {
        Conversation conversation = conversationRepository.findByCustomerIdAndStatus(customerId, "OPEN")
                .orElseGet(() -> {
                    UserDto customer = fetchUserOrThrow(customerId, "Customer not found");
                    Conversation newConv = Conversation.builder()
                            .customerId(customer.getId())
                            .type("DIRECT")
                            .name("Chat với " + customer.getFullName())
                            .avatarUrl(customer.getAvatarUrl())
                            .status("OPEN")
                            .aiEnabled(true)
                            .expireAt(LocalDateTime.now().plusDays(CHAT_RETENTION_DAYS))
                            .build();
                    return conversationRepository.save(newConv);
                });
        if (conversation.getExpireAt() == null) {
            conversation.setExpireAt(LocalDateTime.now().plusDays(CHAT_RETENTION_DAYS));
            conversation = conversationRepository.save(conversation);
        }
        ConversationDTO dto = mapConversations(List.of(conversation), customerId).getFirst();
        redisChatPublisher.publish("/topic/admin/conversations", "update");
        return dto;
    }

    public List<ConversationDTO> getMyConversations(String customerId) {
        return mapConversations(conversationRepository.findByCustomerIdOrderByUpdatedAtDesc(customerId), customerId);
    }

    public List<ConversationDTO> getAllConversations(String adminId) {
        return mapConversations(conversationRepository.findAllByOrderByUpdatedAtDesc(), adminId);
    }

    public List<MessageDTO> getMessages(String conversationId, String cursor, int limit, String requesterId, boolean supportAccess) {
        validateConversationAccess(conversationId, requesterId, supportAccess);
        int safeLimit = Math.min(Math.max(limit, 1), 100);
        PageRequest page = PageRequest.of(0, safeLimit);

        List<ChatMessage> messages = resolveCursorTimestamp(cursor)
                .map(ts -> chatMessageRepository.findByConversationIdAndCreatedAtLessThanOrderByCreatedAtDesc(conversationId, ts, page))
                .orElseGet(() -> chatMessageRepository.findByConversationIdOrderByCreatedAtDesc(conversationId, page));

        List<String> missingSenderIds = messages.stream()
                .filter(m -> m.getSenderName() == null && m.getSenderId() != null)
                .map(ChatMessage::getSenderId)
                .distinct()
                .toList();
        Map<String, UserDto> userMap = fetchUsersMap(missingSenderIds);

        return messages.stream()
                .map(m -> toMessageDTO(m, userMap.get(m.getSenderId())))
                .toList();
    }

    public void markAsRead(String conversationId, String userId, boolean supportAccess) {
        validateConversationAccess(conversationId, userId, supportAccess);
        Query query = Query.query(Criteria.where("conversationId").is(conversationId)
                .and("status").ne("READ")
                .and("senderId").ne(userId));
        mongoTemplate.updateMulti(query, Update.update("status", "READ"), ChatMessage.class);

        redisChatPublisher.publish("/topic/admin/conversations", "update");
        redisChatPublisher.publish("/topic/conversation/" + conversationId + "/read", Map.of("readerId", userId));
    }

    public MessageDTO processMessage(MessageRequest request, String senderId, boolean supportAccess) {
        enforceChatRateLimit(senderId, request.getConversationId());
        Conversation conversation = getAuthorizedConversation(request.getConversationId(), senderId, supportAccess);

        UserDto sender = resolveSender(senderId);

        String contentType = request.getContentType() != null && !request.getContentType().isBlank()
                ? request.getContentType().trim().toUpperCase()
                : "TEXT";
        AttachedOrderDTO attachedOrder = request.getAttachedOrder();
        String content = request.getContent() != null ? request.getContent().trim() : "";

        if ("IMAGE".equals(contentType)) {
            if (request.getMediaUrl() == null || request.getMediaUrl().isBlank()) {
                throw new IllegalArgumentException("Thiếu đường dẫn ảnh đính kèm");
            }
            if (content.isEmpty()) {
                content = "[Hình ảnh]";
            }
        } else if ("ORDER".equals(contentType)) {
            if (attachedOrder == null || (attachedOrder.getOrderId() == null && attachedOrder.getOrderCode() == null)) {
                throw new IllegalArgumentException("Thiếu thông tin đơn hàng đính kèm");
            }
            if (content.isEmpty()) {
                content = attachedOrder.getOrderCode() != null
                        ? "Hỏi về đơn hàng #" + attachedOrder.getOrderCode()
                        : "Hỏi về đơn hàng";
            }
        } else if (content.isEmpty()) {
            throw new IllegalArgumentException("Nội dung tin nhắn không được để trống");
        }

        String replyToId = request.getReplyToId() != null
                ? chatMessageRepository.findById(request.getReplyToId()).map(ChatMessage::getId).orElse(null)
                : null;

        LocalDateTime nextExpiry = LocalDateTime.now().plusDays(CHAT_RETENTION_DAYS);

        ChatMessage message = ChatMessage.builder()
                .conversationId(conversation.getId())
                .senderId(sender.getId())
                .senderName(sender.getFullName())
                .senderAvatar(sender.getAvatarUrl())
                .content(content)
                .contentType(contentType)
                .mediaUrl(request.getMediaUrl())
                .replyToId(replyToId)
                .attachedOrder(attachedOrder)
                .status("SENT")
                .expireAt(nextExpiry)
                .build();

        ChatMessage savedMessage = chatMessageRepository.save(message);

        // Gia hạn TTL 3 ngày cho toàn bộ lịch sử tin nhắn của hội thoại sau mỗi tương tác mới
        mongoTemplate.updateMulti(
                Query.query(Criteria.where("conversationId").is(conversation.getId())),
                Update.update("expireAt", nextExpiry),
                ChatMessage.class
        );

        conversation.setExpireAt(nextExpiry);
        conversation.setLastMessage(Conversation.LastMessage.builder()
                .id(savedMessage.getId())
                .senderId(savedMessage.getSenderId())
                .senderName(savedMessage.getSenderName())
                .senderAvatar(savedMessage.getSenderAvatar())
                .content(savedMessage.getContent())
                .contentType(savedMessage.getContentType())
                .mediaUrl(savedMessage.getMediaUrl())
                .replyToId(savedMessage.getReplyToId())
                .attachedOrder(savedMessage.getAttachedOrder())
                .status(savedMessage.getStatus())
                .createdAt(savedMessage.getCreatedAt())
                .build());
        conversationRepository.save(conversation);

        MessageDTO messageDTO = toMessageDTO(savedMessage, sender);
        redisChatPublisher.publish("/topic/conversation/" + conversation.getId(), messageDTO);
        redisChatPublisher.publish("/topic/admin/conversations", "update");

        boolean isBot = "bot".equals(senderId) || AiAssistantApi.AI_SENDER_ID.equals(senderId);
        if (!isBot) {
            if (supportAccess) {
                eventPublisher.publishEvent(new ChatActivityEvents.StaffReplied(conversation.getId()));
            } else if (conversation.isAiEnabled()) {
                eventPublisher.publishEvent(new ChatActivityEvents.CustomerMessageSent(conversation.getId(), savedMessage.getId()));
            }
        }

        return messageDTO;
    }

    public ConversationDTO toggleAiEnabled(String conversationId, boolean enabled, String adminId) {
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation not found"));
        conversation.setAiEnabled(enabled);
        conversation.setExpireAt(LocalDateTime.now().plusDays(CHAT_RETENTION_DAYS));
        Conversation saved = conversationRepository.save(conversation);
        if (!enabled) {
            eventPublisher.publishEvent(new ChatActivityEvents.StaffReplied(conversationId));
        }
        redisChatPublisher.publish("/topic/admin/conversations", "update");
        return mapConversations(List.of(saved), adminId).getFirst();
    }

    public void validateConversationAccess(String conversationId, String requesterId, boolean supportAccess) {
        getAuthorizedConversation(conversationId, requesterId, supportAccess);
    }

    private void enforceChatRateLimit(String senderId, String conversationId) {
        String key = CHAT_RATE_PREFIX + senderId;
        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            stringRedisTemplate.expire(key, CHAT_RATE_WINDOW);
        }
        if (count != null && count > CHAT_RATE_LIMIT) {
            if (conversationId != null && !conversationId.isBlank()) {
                redisChatPublisher.publish("/topic/conversation/" + conversationId + "/errors",
                        Map.of("code", "RATE_LIMITED", "message", "Bạn gửi tin nhắn quá nhanh (tối đa 10 tin / 10 giây)."));
            }
            throw new IllegalStateException("RATE_LIMITED: Bạn gửi tin nhắn quá nhanh (tối đa 10 tin / 10 giây)");
        }
    }

    private Conversation getAuthorizedConversation(String conversationId, String requesterId, boolean supportAccess) {
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation not found"));
        if (!supportAccess && !conversation.getCustomerId().equals(requesterId)) {
            throw new AccessDeniedException("Bạn không có quyền truy cập cuộc hội thoại này");
        }
        return conversation;
    }

    private List<ConversationDTO> mapConversations(List<Conversation> conversations, String readerId) {
        if (conversations.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> conversationIds = conversations.stream().map(Conversation::getId).toList();
        Map<String, Integer> unreadCounts = aggregateUnreadCounts(conversationIds, readerId);

        List<String> customerIds = conversations.stream()
                .map(Conversation::getCustomerId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<String, UserDto> userMap = fetchUsersMap(customerIds);

        return conversations.stream()
                .map(conv -> toConversationDTO(conv, unreadCounts.getOrDefault(conv.getId(), 0), userMap.get(conv.getCustomerId())))
                .toList();
    }

    private Map<String, Integer> aggregateUnreadCounts(List<String> conversationIds, String readerId) {
        Aggregation aggregation = Aggregation.newAggregation(
                Aggregation.match(Criteria.where("conversationId").in(conversationIds)
                        .and("status").ne("READ")
                        .and("senderId").ne(readerId)),
                Aggregation.group("conversationId").count().as("unreadCount")
        );

        AggregationResults<Document> results =
                mongoTemplate.aggregate(aggregation, ChatMessage.class, Document.class);

        Map<String, Integer> counts = new HashMap<>();
        for (Document row : results.getMappedResults()) {
            Object idObj = row.get("_id");
            Object countObj = row.get("unreadCount");
            if (idObj != null && countObj instanceof Number n) {
                counts.put(idObj.toString(), n.intValue());
            }
        }
        return counts;
    }

    private Optional<LocalDateTime> resolveCursorTimestamp(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDateTime.parse(cursor));
        } catch (Exception ignored) {
            return chatMessageRepository.findById(cursor).map(ChatMessage::getCreatedAt);
        }
    }

    private UserDto resolveSender(String senderId) {
        if ("bot".equals(senderId) || "ai-assistant".equals(senderId)) {
            return UserDto.builder()
                    .id(senderId)
                    .fullName("Trợ lý AI Holiday")
                    .build();
        }
        return fetchUserOrThrow(senderId, "Sender not found");
    }

    private UserDto fetchUserOrThrow(String userId, String notFoundMessage) {
        try {
            UserDto user = userInternalApi.getUserById(userId);
            if (user == null) {
                throw new ResourceNotFoundException(notFoundMessage);
            }
            return user;
        } catch (ResourceNotFoundException e) {
            throw e;
        } catch (Exception e) {
            throw new ResourceNotFoundException(notFoundMessage);
        }
    }

    private Map<String, UserDto> fetchUsersMap(Collection<String> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            return userInternalApi.getUsersByIds(List.copyOf(userIds)).stream()
                    .collect(Collectors.toMap(UserDto::getId, Function.identity(), (a, b) -> a));
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    private ConversationDTO toConversationDTO(Conversation conversation, int unreadCount, UserDto customer) {
        MessageDTO lastMessageDTO = toLastMessageDTO(conversation);

        String name = conversation.getName();
        String avatarUrl = conversation.getAvatarUrl();
        if ("DIRECT".equals(conversation.getType()) && customer != null) {
            name = customer.getFullName();
            avatarUrl = customer.getAvatarUrl();
        }

        return ConversationDTO.builder()
                .id(conversation.getId())
                .type(conversation.getType())
                .name(name != null ? name : (customer != null ? customer.getFullName() : ""))
                .avatarUrl(avatarUrl != null ? avatarUrl : (customer != null ? customer.getAvatarUrl() : ""))
                .participantId(customer != null ? customer.getId() : conversation.getCustomerId())
                .unreadCount(unreadCount)
                .lastMessage(lastMessageDTO)
                .aiEnabled(conversation.isAiEnabled())
                .expireAt(conversation.getExpireAt())
                .createdAt(conversation.getCreatedAt())
                .build();
    }

    private MessageDTO toLastMessageDTO(Conversation conversation) {
        Conversation.LastMessage embedded = conversation.getLastMessage();
        if (embedded != null) {
            return buildMessageDTO(embedded.getId(), conversation.getId(), embedded.getSenderId(),
                    embedded.getSenderName(), embedded.getSenderAvatar(), embedded.getContent(),
                    embedded.getContentType(), embedded.getMediaUrl(), embedded.getReplyToId(),
                    embedded.getAttachedOrder(), embedded.getStatus(), embedded.getCreatedAt());
        }
        ChatMessage fallback = chatMessageRepository.findFirstByConversationIdOrderByCreatedAtDesc(conversation.getId());
        return fallback != null ? toMessageDTO(fallback, null) : null;
    }

    private MessageDTO toMessageDTO(ChatMessage message, UserDto fallbackSender) {
        String senderName = message.getSenderName();
        String senderAvatar = message.getSenderAvatar();
        if (senderName == null && fallbackSender != null) {
            senderName = fallbackSender.getFullName();
            senderAvatar = fallbackSender.getAvatarUrl();
        }
        return buildMessageDTO(message.getId(), message.getConversationId(), message.getSenderId(),
                senderName, senderAvatar, message.getContent(), message.getContentType(),
                message.getMediaUrl(), message.getReplyToId(), message.getAttachedOrder(),
                message.getStatus(), message.getCreatedAt());
    }

    private MessageDTO buildMessageDTO(String id, String conversationId, String senderId,
                                       String senderName, String senderAvatar, String content,
                                       String contentType, String mediaUrl, String replyToId,
                                       AttachedOrderDTO attachedOrder, String status, LocalDateTime createdAt) {
        return MessageDTO.builder()
                .id(id)
                .conversationId(conversationId)
                .senderId(senderId)
                .senderName(senderName != null ? senderName : "Unknown")
                .senderAvatar(senderAvatar)
                .content(content)
                .contentType(contentType)
                .mediaUrl(mediaUrl)
                .replyToId(replyToId)
                .attachedOrder(attachedOrder)
                .status(status)
                .createdAt(createdAt)
                .build();
    }
}

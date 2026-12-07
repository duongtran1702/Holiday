package atmin.modules.chat.service;

import atmin.chat.redis.RedisChatPublisher;
import atmin.common.exception.ResourceNotFoundException;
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
import org.springframework.data.domain.PageRequest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationResults;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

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

    private final ConversationRepository conversationRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final MongoTemplate mongoTemplate;
    private final UserInternalApi userInternalApi;
    private final RedisChatPublisher redisChatPublisher;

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
                            .build();
                    return conversationRepository.save(newConv);
                });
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
        PageRequest page = PageRequest.of(0, limit);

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
        Conversation conversation = getAuthorizedConversation(request.getConversationId(), senderId, supportAccess);

        String notFoundMsg = "bot".equals(senderId)
                ? "Bot not found, please create bot user first"
                : "Sender not found";
        UserDto sender = fetchUserOrThrow(senderId, notFoundMsg);

        String replyToId = request.getReplyToId() != null
                ? chatMessageRepository.findById(request.getReplyToId()).map(ChatMessage::getId).orElse(null)
                : null;

        ChatMessage message = ChatMessage.builder()
                .conversationId(conversation.getId())
                .senderId(sender.getId())
                .senderName(sender.getFullName())
                .senderAvatar(sender.getAvatarUrl())
                .content(request.getContent())
                .contentType(request.getContentType() != null ? request.getContentType() : "TEXT")
                .mediaUrl(request.getMediaUrl())
                .replyToId(replyToId)
                .status("SENT")
                .build();

        ChatMessage savedMessage = chatMessageRepository.save(message);

        conversation.setLastMessage(Conversation.LastMessage.builder()
                .id(savedMessage.getId())
                .senderId(savedMessage.getSenderId())
                .senderName(savedMessage.getSenderName())
                .senderAvatar(savedMessage.getSenderAvatar())
                .content(savedMessage.getContent())
                .contentType(savedMessage.getContentType())
                .mediaUrl(savedMessage.getMediaUrl())
                .replyToId(savedMessage.getReplyToId())
                .status(savedMessage.getStatus())
                .createdAt(savedMessage.getCreatedAt())
                .build());
        conversationRepository.save(conversation);

        MessageDTO messageDTO = toMessageDTO(savedMessage, sender);
        redisChatPublisher.publish("/topic/conversation/" + conversation.getId(), messageDTO);
        redisChatPublisher.publish("/topic/admin/conversations", "update");

        return messageDTO;
    }

    public void validateConversationAccess(String conversationId, String requesterId, boolean supportAccess) {
        getAuthorizedConversation(conversationId, requesterId, supportAccess);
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

        AggregationResults<UnreadCountResult> results =
                mongoTemplate.aggregate(aggregation, ChatMessage.class, UnreadCountResult.class);

        Map<String, Integer> counts = new HashMap<>();
        for (UnreadCountResult row : results.getMappedResults()) {
            counts.put(row.id(), row.unreadCount());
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
                .createdAt(conversation.getCreatedAt())
                .build();
    }

    private MessageDTO toLastMessageDTO(Conversation conversation) {
        Conversation.LastMessage embedded = conversation.getLastMessage();
        if (embedded != null) {
            return buildMessageDTO(embedded.getId(), conversation.getId(), embedded.getSenderId(),
                    embedded.getSenderName(), embedded.getSenderAvatar(), embedded.getContent(),
                    embedded.getContentType(), embedded.getMediaUrl(), embedded.getReplyToId(),
                    embedded.getStatus(), embedded.getCreatedAt());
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
                message.getMediaUrl(), message.getReplyToId(), message.getStatus(), message.getCreatedAt());
    }

    private MessageDTO buildMessageDTO(String id, String conversationId, String senderId,
                                       String senderName, String senderAvatar, String content,
                                       String contentType, String mediaUrl, String replyToId,
                                       String status, LocalDateTime createdAt) {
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
                .status(status)
                .createdAt(createdAt)
                .build();
    }

    private record UnreadCountResult(String id, int unreadCount) {
    }
}

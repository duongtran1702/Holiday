package atmin.modules.chat.service;

import atmin.modules.chat.config.ChatSubscriptionSecurityConfig;
import atmin.modules.chat.dto.MessageRequest;
import atmin.modules.chat.dto.AttachedOrderDTO;
import atmin.modules.chat.entity.ChatMessage;
import atmin.modules.chat.entity.Conversation;
import atmin.modules.chat.repository.ChatMessageRepository;
import atmin.modules.chat.repository.ConversationRepository;
import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import atmin.realtime.redis.RedisChatPublisher;
import atmin.shared.client.user.UserClient;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ChatRateLimitAndLockTest {

    @Test
    @SuppressWarnings("unchecked")
    void enforcesChatRateLimit10MessagesPer10Seconds() {
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ChatMessageRepository msgRepo = mock(ChatMessageRepository.class);
        RedisChatPublisher publisher = mock(RedisChatPublisher.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);

        ChatService chatService = new ChatService(
                convRepo, msgRepo, mock(MongoTemplate.class), mock(UserInternalApi.class),
                publisher, redis, mock(ApplicationEventPublisher.class));

        when(convRepo.findById("conv-1")).thenReturn(Optional.of(
                Conversation.builder().id("conv-1").customerId("u-1").build()));
        when(valueOps.increment("rate:chat:u-1")).thenReturn(11L);

        MessageRequest req = new MessageRequest();
        req.setConversationId("conv-1");
        req.setContent("spam");

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> chatService.processMessage(req, "u-1", false));
        assertTrue(ex.getMessage().contains("RATE_LIMITED"));
        verify(publisher).publish(eq("/topic/conversation/conv-1/errors"), anyMap());
        verify(valueOps, never()).increment(eq("rate:chat:other"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void sets10SecondTtlOnFirstRateChatMessage() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment("rate:chat:u-2")).thenReturn(1L);

        ConversationRepository convRepo = mock(ConversationRepository.class);
        when(convRepo.findById("conv-2")).thenThrow(new IllegalStateException("stop-after-rate-check"));

        ChatService chatService = new ChatService(
                convRepo, mock(ChatMessageRepository.class), mock(MongoTemplate.class),
                mock(UserInternalApi.class), mock(RedisChatPublisher.class), redis,
                mock(ApplicationEventPublisher.class));

        MessageRequest req = new MessageRequest();
        req.setConversationId("conv-2");
        req.setContent("hello");

        assertThrows(IllegalStateException.class, () -> chatService.processMessage(req, "u-2", false));
        verify(redis).expire("rate:chat:u-2", Duration.ofSeconds(10));
    }

    @Test
    void blocksLockedUserOnWebSocketSendFrame() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.hasKey("locked_user:uid-locked")).thenReturn(true);

        ChatSubscriptionSecurityConfig config = new ChatSubscriptionSecurityConfig(
                mock(ConversationRepository.class), mock(UserClient.class), redis);

        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SEND);
        accessor.setDestination("/app/chat.send");
        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken("user@test.com", null, List.of());
        auth.setDetails("uid-locked");
        accessor.setUser(auth);
        Message<byte[]> msg = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

        var registration = new ChannelRegistration() {
            public List<ChannelInterceptor> exposed() {
                return super.getInterceptors();
            }
        };
        config.configureClientInboundChannel(registration);
        var interceptor = registration.exposed().getFirst();

        assertThrows(AccessDeniedException.class,
                () -> interceptor.preSend(msg, mock(MessageChannel.class)));
    }

    @Test
    void clampsMessageLimitBetween1And100() {
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ChatMessageRepository msgRepo = mock(ChatMessageRepository.class);
        ChatService chatService = new ChatService(
                convRepo, msgRepo, mock(MongoTemplate.class), mock(UserInternalApi.class),
                mock(RedisChatPublisher.class), mock(StringRedisTemplate.class),
                mock(ApplicationEventPublisher.class));

        when(convRepo.findById("conv-1")).thenReturn(Optional.of(
                Conversation.builder().id("conv-1").customerId("u-1").build()));
        when(msgRepo.findByConversationIdOrderByCreatedAtDesc(eq("conv-1"), any(Pageable.class)))
                .thenReturn(List.of());

        chatService.getMessages("conv-1", null, 99999, "u-1", false);
        chatService.getMessages("conv-1", null, 0, "u-1", false);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(msgRepo, times(2)).findByConversationIdOrderByCreatedAtDesc(eq("conv-1"), captor.capture());
        assertEquals(100, captor.getAllValues().get(0).getPageSize());
        assertEquals(1, captor.getAllValues().get(1).getPageSize());
    }

    @Test
    @SuppressWarnings("unchecked")
    void slidesThreeDayTtlAndPersistsAttachedOrderAndTriggersAiEvent() {
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ChatMessageRepository msgRepo = mock(ChatMessageRepository.class);
        MongoTemplate mongoTemplate = mock(MongoTemplate.class);
        UserInternalApi userApi = mock(UserInternalApi.class);
        RedisChatPublisher publisher = mock(RedisChatPublisher.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);

        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment("rate:chat:u-1")).thenReturn(1L);
        when(convRepo.findById("conv-order")).thenReturn(Optional.of(
                Conversation.builder().id("conv-order").customerId("u-1").aiEnabled(true).build()));
        when(userApi.getUserById("u-1")).thenReturn(
                UserDto.builder().id("u-1").fullName("Khách A").build());
        when(msgRepo.save(any(ChatMessage.class))).thenAnswer(inv -> {
            ChatMessage m = inv.getArgument(0);
            m.setId("msg-99");
            return m;
        });

        ChatService chatService = new ChatService(convRepo, msgRepo, mongoTemplate, userApi, publisher, redis, eventPublisher);

        AttachedOrderDTO orderAttachment = AttachedOrderDTO.builder()
                .orderId("ord-1")
                .orderCode(10088L)
                .status("PENDING")
                .paymentMethod("COD")
                .build();
        MessageRequest req = new MessageRequest();
        req.setConversationId("conv-order");
        req.setContentType("ORDER");
        req.setContent("Cho mình hỏi đơn #10088 giao chưa?");
        req.setAttachedOrder(orderAttachment);

        var dto = chatService.processMessage(req, "u-1", false);

        assertEquals("ORDER", dto.getContentType());
        assertNotNull(dto.getAttachedOrder());
        assertEquals(10088L, dto.getAttachedOrder().getOrderCode());
        verify(mongoTemplate).updateMulti(any(Query.class), any(Update.class), eq(ChatMessage.class));
        verify(convRepo).save(argThat(c -> c.getExpireAt() != null));
        verify(eventPublisher).publishEvent(argThat((Object ev) ->
                ev instanceof ChatActivityEvents.CustomerMessageSent(String cid, String mid)
                        && "conv-order".equals(cid) && "msg-99".equals(mid)));
    }
}

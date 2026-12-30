package atmin.modules.chat.service;

import atmin.modules.ai.api.AiAssistantApi;
import atmin.modules.ai.api.AiChatContextRequest;
import atmin.modules.ai.api.AiChatContextRequest.ChatTurn;
import atmin.modules.ai.api.AiChatContextRequest.OrderContext;
import atmin.modules.ai.client.GeminiClient;
import atmin.modules.ai.client.StoreCatalogClient;
import atmin.modules.ai.config.AiProperties;
import atmin.modules.ai.service.AiAssistantServiceImpl;
import atmin.modules.ai.service.StoreAdvisorFallback;
import atmin.modules.chat.entity.ChatMessage;
import atmin.modules.chat.entity.Conversation;
import atmin.modules.chat.repository.ChatMessageRepository;
import atmin.modules.chat.repository.ConversationRepository;
import atmin.modules.product.api.ProductDto;
import atmin.modules.user.api.UserInternalApi;
import atmin.realtime.redis.RedisChatPublisher;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AiAssistantAndTtlTest {

    @Test
    void aiModuleFallsBackToStoreGroundedAdvisorWhenGeminiKeyMissing() {
        AiProperties props = new AiProperties();
        props.setEnabled(true);
        props.setGeminiApiKey("");
        GeminiClient geminiClient = new GeminiClient(new ObjectMapper(), props);
        StoreCatalogClient catalogClient = mock(StoreCatalogClient.class);
        when(catalogClient.fetchActiveCatalog()).thenReturn(List.of(
                ProductDto.builder().id("p1").name("Áo Polo").status("ACTIVE").sizes(Set.of("S", "M", "L", "XL")).build()
        ));

        AiAssistantServiceImpl aiService = new AiAssistantServiceImpl(geminiClient, catalogClient, new StoreAdvisorFallback());

        AiChatContextRequest orderCtx = AiChatContextRequest.builder()
                .conversationId("conv-1")
                .customerName("Minh")
                .messages(List.of(ChatTurn.builder()
                        .fromAssistant(false)
                        .contentType("ORDER")
                        .content("Kiểm tra giúp mình đơn này")
                        .order(OrderContext.builder()
                                .orderId("ord-1").orderCode(2026L).status("PENDING")
                                .paymentMethod("COD").paymentStatus("UNPAID")
                                .totalAmount(BigDecimal.valueOf(350_000))
                                .build())
                        .build()))
                .build();
        String orderReply = aiService.generateChatReply(orderCtx);
        assertTrue(orderReply.contains("#2026"));
        assertTrue(orderReply.contains("Chờ xác nhận"));

        AiChatContextRequest sizeCtx = AiChatContextRequest.builder()
                .conversationId("conv-1")
                .customerName("Minh")
                .messages(List.of(ChatTurn.builder()
                        .fromAssistant(false)
                        .contentType("TEXT")
                        .content("Mình cao 1m72 nặng 65kg mặc size gì vừa?")
                        .build()))
                .build();
        String sizeReply = aiService.generateChatReply(sizeCtx);
        assertTrue(sizeReply.contains("L"));
    }

    @Test
    void aiDoesNotReplyIfStaffAlreadyAnsweredWithinWaitWindow() {
        ConversationRepository convRepo = mock(ConversationRepository.class);
        ChatMessageRepository msgRepo = mock(ChatMessageRepository.class);
        ChatService chatService = mock(ChatService.class);
        AiAssistantApi aiApi = mock(AiAssistantApi.class);
        AiProperties props = new AiProperties();
        props.setEnabled(true);
        props.setReplyDelaySeconds(15);

        AiReplyCoordinator coordinator = new AiReplyCoordinator(
                convRepo, msgRepo, chatService, aiApi, props,
                mock(UserInternalApi.class), mock(RedisChatPublisher.class));

        when(convRepo.findById("conv-1")).thenReturn(Optional.of(
                Conversation.builder().id("conv-1").customerId("cust-1").aiEnabled(true).build()));
        when(msgRepo.findByConversationIdOrderByCreatedAtDesc(eq("conv-1"), any(Pageable.class)))
                .thenReturn(List.of(
                        ChatMessage.builder().id("m-staff").senderId("staff-1").content("Shop chào bạn").build(),
                        ChatMessage.builder().id("m-cust").senderId("cust-1").content("Alo shop").build()
                ));

        coordinator.executeAutoReplyIfUnanswered("conv-1", "m-cust");

        verifyNoInteractions(aiApi);
        verifyNoInteractions(chatService);
    }
}

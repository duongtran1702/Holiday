package atmin.modules.ai.api;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiChatContextRequest {

    private String conversationId;
    private String customerName;
    private List<ChatTurn> messages;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ChatTurn {
        private boolean fromAssistant;
        private String senderName;
        private String content;
        private String contentType;
        private String mediaUrl;
        private OrderContext order;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderContext {
        private String orderId;
        private Long orderCode;
        private String status;
        private String paymentStatus;
        private String paymentMethod;
        private BigDecimal totalAmount;
        private List<OrderItemContext> items;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderItemContext {
        private String productName;
        private String selectedSize;
        private Integer quantity;
    }
}

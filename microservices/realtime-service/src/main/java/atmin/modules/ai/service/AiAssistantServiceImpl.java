package atmin.modules.ai.service;

import atmin.modules.ai.api.AiAssistantApi;
import atmin.modules.ai.api.AiChatContextRequest;
import atmin.modules.ai.api.AiChatContextRequest.ChatTurn;
import atmin.modules.ai.api.AiChatContextRequest.OrderContext;
import atmin.modules.ai.client.GeminiClient;
import atmin.modules.ai.client.StoreCatalogClient;
import atmin.modules.product.api.ProductDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AiAssistantServiceImpl implements AiAssistantApi {

    private final GeminiClient geminiClient;
    private final StoreCatalogClient storeCatalogClient;
    private final StoreAdvisorFallback fallbackAdvisor;

    @Override
    public String generateChatReply(AiChatContextRequest request) {
        List<ProductDto> catalog = storeCatalogClient.fetchActiveCatalog();
        if (geminiClient.isConfigured()) {
            String systemPrompt = buildSystemPrompt(request.getCustomerName(), catalog);
            String conversationPrompt = buildConversationPrompt(request.getMessages());
            String latestImageUrl = findLatestCustomerImageUrl(request.getMessages());
            Optional<String> geminiReply = geminiClient.generateText(systemPrompt, conversationPrompt, latestImageUrl);
            if (geminiReply.isPresent()) {
                return geminiReply.get();
            }
        }
        return fallbackAdvisor.generateFallbackReply(request, catalog);
    }

    private String buildSystemPrompt(String customerName, List<ProductDto> catalog) {
        StringBuilder sb = new StringBuilder();
        sb.append("Bạn là nhân viên tư vấn của shop thời trang Holiday Fashion. ");
        sb.append("Trả lời tiếng Việt tự nhiên, lịch sự, ngắn gọn (tối đa 4-5 câu), đi thẳng vào vấn đề.\n");
        sb.append("Tên khách hàng: ").append(customerName != null ? customerName : "Quý khách").append(".\n");
        sb.append("Chính sách shop:\n");
        sb.append("- Đổi trả trong 7 ngày kể từ khi nhận hàng nếu còn nguyên tem mác (hỗ trợ tại mục Đổi trả).\n");
        sb.append("- Phí ship: Miễn phí với đơn từ 500.000đ trở lên; đơn dưới 500.000đ phí ship 30.000đ toàn quốc.\n");
        sb.append("- Size áo chuẩn từng mẫu: S (47-53kg, 1m55-1m63), M (53-62kg, 1m62-1m70), L (62-70kg, 1m68-1m76), XL (70-80kg, 1m73-1m82).\n");
        sb.append("- Nếu cần kiểm tra thủ công phức tạp hơn, nhắn khách chờ nhân viên phản hồi thêm (không bịa thông tin).\n");
        if (!catalog.isEmpty()) {
            sb.append("Danh sách sản phẩm đang bán hiện tại:\n");
            catalog.stream()
                    .filter(p -> "ACTIVE".equalsIgnoreCase(p.getStatus()))
                    .limit(15)
                    .forEach(p -> sb.append("- ").append(p.getName())
                            .append(" | Danh mục: ").append(p.getCategory() != null ? p.getCategory() : "Khác")
                            .append(" | Giá: ").append(fallbackAdvisor.formatVnd(p.resolveEffectivePrice()))
                            .append(" | Size còn hàng: ").append(fallbackAdvisor.formatInStockSizes(p))
                            .append("\n"));
        }
        return sb.toString();
    }

    private String buildConversationPrompt(List<ChatTurn> turns) {
        StringBuilder sb = new StringBuilder("Lịch sử trò chuyện gần đây:\n");
        if (turns != null) {
            for (ChatTurn turn : turns) {
                String speaker = turn.isFromAssistant()
                        ? "Shop/AI"
                        : (turn.getSenderName() != null ? turn.getSenderName() : "Khách");
                sb.append(speaker).append(": ");
                if (turn.getContent() != null && !turn.getContent().isBlank()) {
                    sb.append(turn.getContent());
                }
                if (turn.getOrder() != null) {
                    OrderContext o = turn.getOrder();
                    sb.append(" [Đính kèm đơn #").append(o.getOrderCode())
                            .append(" - Trạng thái: ").append(fallbackAdvisor.translateOrderStatus(o.getStatus()))
                            .append(" - Thanh toán: ").append(o.getPaymentMethod())
                            .append(" (").append(o.getPaymentStatus()).append(")")
                            .append(" - Tổng: ").append(fallbackAdvisor.formatVnd(o.getTotalAmount())).append("]");
                    if (o.getItems() != null && !o.getItems().isEmpty()) {
                        sb.append(" Sản phẩm: ");
                        o.getItems().forEach(it -> sb.append(it.getProductName())
                                .append(" (Size ").append(it.getSelectedSize())
                                .append(" x").append(it.getQuantity()).append("), "));
                    }
                }
                if ("IMAGE".equalsIgnoreCase(turn.getContentType()) && turn.getMediaUrl() != null) {
                    sb.append(" [Khách gửi ảnh]");
                }
                sb.append("\n");
            }
        }
        sb.append("Hãy trả lời tin nhắn mới nhất của khách hàng.");
        return sb.toString();
    }

    private String findLatestCustomerImageUrl(List<ChatTurn> turns) {
        if (turns == null) {
            return null;
        }
        for (int i = turns.size() - 1; i >= 0; i--) {
            ChatTurn turn = turns.get(i);
            if (!turn.isFromAssistant()
                    && "IMAGE".equalsIgnoreCase(turn.getContentType())
                    && turn.getMediaUrl() != null) {
                return turn.getMediaUrl();
            }
        }
        return null;
    }
}

package atmin.modules.ai.service;

import atmin.modules.ai.api.AiChatContextRequest;
import atmin.modules.ai.api.AiChatContextRequest.ChatTurn;
import atmin.modules.ai.api.AiChatContextRequest.OrderContext;
import atmin.modules.product.api.ProductDto;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class StoreAdvisorFallback {

    private static final Pattern WEIGHT_PATTERN = Pattern.compile("(\\d{2,3})\\s*kg", Pattern.CASE_INSENSITIVE);
    private static final Pattern HEIGHT_CM_PATTERN = Pattern.compile("(\\d{3})\\s*cm", Pattern.CASE_INSENSITIVE);
    private static final Pattern HEIGHT_M_PATTERN = Pattern.compile("1[m.,](\\d{1,2})", Pattern.CASE_INSENSITIVE);

    public String generateFallbackReply(AiChatContextRequest request, List<ProductDto> catalog) {
        String customerName = (request.getCustomerName() != null && !request.getCustomerName().isBlank())
                ? request.getCustomerName()
                : "bạn";
        List<ChatTurn> turns = request.getMessages() != null ? request.getMessages() : List.of();

        OrderContext latestOrder = null;
        boolean hasImage = false;
        StringBuilder combinedQuestion = new StringBuilder();

        for (int i = turns.size() - 1; i >= 0; i--) {
            ChatTurn turn = turns.get(i);
            if (turn.isFromAssistant()) {
                break;
            }
            if (latestOrder == null && turn.getOrder() != null) {
                latestOrder = turn.getOrder();
            }
            if ("IMAGE".equalsIgnoreCase(turn.getContentType()) && turn.getMediaUrl() != null) {
                hasImage = true;
            }
            if (turn.getContent() != null) {
                combinedQuestion.append(" ").append(turn.getContent().toLowerCase(Locale.ROOT));
            }
        }

        if (latestOrder != null) {
            return buildOrderSupportReply(customerName, latestOrder, combinedQuestion.toString());
        }

        String text = combinedQuestion.toString().trim();
        if (hasImage && (text.isEmpty() || text.contains("[hình ảnh]"))) {
            return "Chào " + customerName + ", shop đã nhận được hình ảnh bạn gửi. Bạn cần mình kiểm tra sản phẩm, tư vấn chọn size S–M–L–XL hay hỗ trợ đổi/trả cứ nhắn rõ thêm nhé, nhân viên shop cũng sẽ xem trực tiếp ngay khi có mặt!";
        }

        String sizeAdvice = tryBuildSizeAdvice(text);
        if (sizeAdvice != null) {
            return "Chào " + customerName + ", " + sizeAdvice;
        }

        if (text.contains("đổi") || text.contains("trả") || text.contains("hoàn tiền")) {
            return "Chào " + customerName + ", Holiday Fashion hỗ trợ đổi/trả trong vòng 7 ngày kể từ khi nhận hàng đối với sản phẩm còn nguyên tem mác. Bạn có thể tạo yêu cầu trực tiếp tại mục \"Đổi trả\" hoặc đính kèm đơn hàng vào đây để shop kiểm tra nhanh nhé!";
        }

        if (text.contains("ship") || text.contains("vận chuyển") || text.contains("giao hàng")) {
            return "Chào " + customerName + ", đơn hàng từ 500.000đ được miễn phí vận chuyển, đơn dưới 500.000đ phí ship đồng giá 30.000đ toàn quốc (dự kiến giao 2–3 ngày). Bạn cần kiểm tra đơn cụ thể có thể bấm nút Đính kèm đơn hàng ngay trong khung chat này nhé!";
        }

        List<ProductDto> matchedProducts = findMatchingProducts(text, catalog);
        if (!matchedProducts.isEmpty()) {
            StringBuilder reply = new StringBuilder("Chào " + customerName + ", hiện shop có các mẫu phù hợp bạn đang quan tâm:\n");
            for (ProductDto p : matchedProducts.stream().limit(3).toList()) {
                reply.append("• ").append(p.getName())
                        .append(" — ").append(formatVnd(p.resolveEffectivePrice()))
                        .append(" (Còn size: ").append(formatInStockSizes(p)).append(")\n");
            }
            reply.append("Bạn muốn tư vấn chọn size cho mẫu nào có thể cho shop biết chiều cao & cân nặng nhé!");
            return reply.toString();
        }

        if (hasImage) {
            return "Chào " + customerName + ", mình đã ghi nhận ảnh kèm câu hỏi của bạn. Hiện nhân viên đang tạm bận đôi chút và sẽ xem chi tiết ảnh để hỗ trợ chuẩn xác nhất ngay khi trực tuyến lại; nếu cần tư vấn size S–M–L–XL hoặc kiểm tra đơn hàng, bạn gửi thêm thông số hoặc đính kèm đơn giúp mình nhé!";
        }

        return "Chào " + customerName + ", hiện nhân viên tư vấn đang bận trong giây lát. Bạn có thể chia sẻ nhu cầu (mẫu áo quan tâm, chiều cao/cân nặng để gợi ý size S–M–L–XL, hoặc đính kèm trực tiếp đơn hàng đã đặt), trợ lý AI sẽ hỗ trợ ngay và nhân viên sẽ tiếp nối khi có mặt ạ!";
    }

    public String formatVnd(BigDecimal amount) {
        if (amount == null) return "0đ";
        NumberFormat nf = NumberFormat.getNumberInstance(Locale.of("vi", "VN"));
        return nf.format(amount) + "đ";
    }

    public String formatInStockSizes(ProductDto product) {
        if (product.getStock() == null || product.getStock().isEmpty()) {
            return product.getSizes() != null && !product.getSizes().isEmpty()
                    ? String.join(", ", product.getSizes())
                    : "S, M, L, XL";
        }
        List<String> available = product.getStock().entrySet().stream()
                .filter(e -> e.getValue() != null && e.getValue() > 0)
                .map(Map.Entry::getKey)
                .toList();
        return available.isEmpty() ? "Đang tạm hết" : String.join(", ", available);
    }

    public String translateOrderStatus(String status) {
        if (status == null) return "Đang xử lý";
        return switch (status.toUpperCase(Locale.ROOT)) {
            case "PENDING" -> "Chờ xác nhận";
            case "CONFIRMED" -> "Đã xác nhận";
            case "SHIPPING" -> "Đang giao hàng";
            case "DELIVERED" -> "Đã giao thành công";
            case "CANCELLED" -> "Đã hủy";
            default -> status;
        };
    }

    private String buildOrderSupportReply(String customerName, OrderContext order, String question) {
        String codeText = order.getOrderCode() != null ? "#" + order.getOrderCode() : order.getOrderId();
        String statusText = translateOrderStatus(order.getStatus());
        StringBuilder sb = new StringBuilder();
        sb.append("Chào ").append(customerName).append(", mình đã xem thông tin đơn hàng ").append(codeText)
                .append(" (Tổng ").append(formatVnd(order.getTotalAmount())).append("):\n")
                .append("• Trạng thái hiện tại: ").append(statusText)
                .append(" · Thanh toán: ").append(order.getPaymentMethod() != null ? order.getPaymentMethod() : "COD");
        if (order.getPaymentStatus() != null) {
            sb.append(" (").append("PAID".equalsIgnoreCase(order.getPaymentStatus()) ? "Đã thanh toán" : order.getPaymentStatus()).append(")");
        }
        sb.append(".\n");

        if (question.contains("hủy")) {
            if ("PENDING".equalsIgnoreCase(order.getStatus())) {
                sb.append("Đơn này đang ở trạng thái Chờ xác nhận nên bạn có thể bấm Hủy đơn trực tiếp trong mục Lịch sử đơn hàng nhé.");
            } else {
                sb.append("Vì đơn đã chuyển sang \"").append(statusText).append("\", hệ thống không tự hủy được; nhân viên shop sẽ kiểm tra và hỗ trợ xử lý cho bạn ngay khi phản hồi.");
            }
        } else if (question.contains("đổi") || question.contains("trả") || question.contains("lỗi")
                || question.contains("chật") || question.contains("rộng")) {
            if ("DELIVERED".equalsIgnoreCase(order.getStatus())) {
                sb.append("Đơn đã giao thành công, bạn đủ điều kiện gửi yêu cầu đổi/trả trong vòng 7 ngày tại mục \"Đổi trả\" (có thể gửi thêm ảnh sản phẩm ngay tại đây để shop xem trước).");
            } else {
                sb.append("Đơn đang ở trạng thái \"").append(statusText).append("\"; sau khi nhận hàng nếu không vừa size hoặc lỗi, shop hỗ trợ đổi/trả trong 7 ngày ạ.");
            }
        } else {
            sb.append("Bạn cần kiểm tra thêm về giao nhận, đổi size hay hỗ trợ đặc biệt cho đơn này, cứ nhắn chi tiết để shop/nhân viên xử lý nhé!");
        }
        return sb.toString();
    }

    private String tryBuildSizeAdvice(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Matcher wMatcher = WEIGHT_PATTERN.matcher(text);
        if (!wMatcher.find()) {
            if (text.contains("chọn size") || text.contains("bảng size")) {
                return "bạn cho shop xin chiều cao và cân nặng nhé! Tham khảo nhanh: S (47–53kg), M (53–62kg), L (62–70kg), XL (70–80kg).";
            }
            return null;
        }
        int weight = Integer.parseInt(wMatcher.group(1));
        Integer heightCm = extractHeightCm(text);
        String recommended;
        if (weight < 53) {
            recommended = "S";
        } else if (weight < 62) {
            recommended = "M";
        } else if (weight < 70) {
            recommended = "L";
        } else {
            recommended = "XL";
        }
        if (heightCm != null && heightCm >= 175 && ("S".equals(recommended) || "M".equals(recommended))) {
            recommended = "M".equals(recommended) ? "L" : "M";
        }
        return "với cân nặng khoảng " + weight + "kg"
                + (heightCm != null ? " và cao " + heightCm + "cm" : "")
                + ", bạn mặc size **" + recommended + "** sẽ vừa đẹp (thích mặc rộng thoải mái có thể nhích lên 1 size).";
    }

    private Integer extractHeightCm(String text) {
        Matcher cm = HEIGHT_CM_PATTERN.matcher(text);
        if (cm.find()) {
            return Integer.parseInt(cm.group(1));
        }
        Matcher m = HEIGHT_M_PATTERN.matcher(text);
        if (m.find()) {
            String tail = m.group(1);
            int val = Integer.parseInt(tail.length() == 1 ? tail + "0" : tail);
            return 100 + val;
        }
        return null;
    }

    private List<ProductDto> findMatchingProducts(String text, List<ProductDto> catalog) {
        if (text == null || text.isBlank() || catalog.isEmpty()) {
            return List.of();
        }
        List<ProductDto> matches = new ArrayList<>();
        for (ProductDto p : catalog) {
            if (!"ACTIVE".equalsIgnoreCase(p.getStatus())) continue;
            String nameLower = p.getName() != null ? p.getName().toLowerCase(Locale.ROOT) : "";
            String catLower = p.getCategory() != null ? p.getCategory().toLowerCase(Locale.ROOT) : "";
            boolean matched = false;
            for (String token : text.split("\\s+")) {
                if (token.length() >= 2 && (nameLower.contains(token) || catLower.contains(token))) {
                    matched = true;
                    break;
                }
            }
            if (matched) {
                matches.add(p);
            }
        }
        if (matches.isEmpty() && (text.contains("sản phẩm") || text.contains("mẫu")
                || text.contains("giá") || text.contains("tư vấn") || text.contains("sale") || text.contains("giảm"))) {
            return catalog.stream().filter(p -> "ACTIVE".equalsIgnoreCase(p.getStatus())).limit(3).toList();
        }
        return matches;
    }
}

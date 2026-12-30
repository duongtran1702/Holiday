package atmin.modules.wishlist.service;

import atmin.modules.user.api.UserDto;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

@Service
@RequiredArgsConstructor
@Slf4j
public class WishlistEmailService {

    private final JavaMailSender mailSender;
    private final TemplateEngine templateEngine;

    @Value("${spring.mail.from:atmin@atmin.io.vn}")
    private String fromEmail;

    @Value("${spring.mail.from-name:Holiday Fashion}")
    private String fromName;

    @Value("${spring.mail.password:}")
    private String mailPassword;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    @Async
    public void sendWishlistAlertEmail(
            UserDto user,
            String alertType,
            String productName,
            String priceText,
            String size,
            String color,
            String actionPath,
            String discountPercent) {
        if (user == null || user.getEmail() == null || user.getEmail().isBlank()
                || "offline@holiday.local".equalsIgnoreCase(user.getEmail())) {
            return;
        }
        if (mailPassword == null || mailPassword.isBlank() || "your_app_password".equals(mailPassword)) {
            log.debug("[Wishlist Email] Bỏ qua gửi email do chưa cấu hình MAIL_PASSWORD ({})", user.getEmail());
            return;
        }
        try {
            boolean isRestock = "WISHLIST_RESTOCKED".equals(alertType);
            String subject = isRestock
                    ? "Có hàng lại rồi: " + productName + " (" + formatVariant(size, color) + ")"
                    : "Giảm giá " + (discountPercent != null ? "-" + discountPercent + "%" : "mới") + ": " + productName;

            Context context = new Context();
            context.setVariable("shopName", fromName);
            context.setVariable("customerName", user.getFullName() != null ? user.getFullName() : "Quý khách");
            context.setVariable("isRestock", isRestock);
            context.setVariable("productName", productName);
            context.setVariable("variantLabel", formatVariant(size, color));
            context.setVariable("priceText", priceText);
            context.setVariable("discountPercent", discountPercent);
            context.setVariable("targetUrl", frontendUrl + actionPath);

            String html = templateEngine.process("email/wishlist-alert", context);
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromEmail, fromName);
            helper.setTo(user.getEmail());
            helper.setSubject(subject);
            helper.setText(html, true);
            mailSender.send(message);
        } catch (Exception ex) {
            log.warn("[Wishlist Email] Không thể gửi email thông báo tới {}: {}", user.getEmail(), ex.getMessage());
        }
    }

    private String formatVariant(String size, String color) {
        boolean hasSize = size != null && !size.isBlank();
        boolean hasColor = color != null && !color.isBlank();
        if (hasSize && hasColor) {
            return "Size " + size + " · " + color;
        }
        return hasSize ? "Size " + size : (hasColor ? color : "Mặc định");
    }
}

package atmin.modules.auth.service;

import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthEmailServiceImpl implements IAuthEmailService {

    private static final int MAX_RETRIES = 3;
    private static final long INITIAL_BACKOFF_MS = 1000L;

    private final JavaMailSender mailSender;

    @Value("${spring.mail.from}")
    private String fromEmail;

    @Value("${spring.mail.from-name:Holiday Fashion}")
    private String fromName;

    @Value("${spring.mail.password:}")
    private String mailPassword;

    private boolean isDefaultConfig() {
        return mailPassword == null || mailPassword.isEmpty() || mailPassword.equals("your_app_password");
    }

    @Override
    @Async
    public void sendResetPasswordEmail(String toEmail, String token, Runnable onFailure) {
        String content = "<h3>Xin chào,</h3>"
                + "<p>Bạn đã yêu cầu đặt lại mật khẩu cho tài khoản mua sắm tại shop của chúng tôi bằng email này.</p>"
                + "<p>Vui lòng sử dụng mã bảo mật (OTP) dưới đây để thực hiện thay đổi mật khẩu của bạn:</p>"
                + "<p style='font-size: 24px; letter-spacing: 5px; font-weight: bold; color: #1e88e5; background-color: #f5f5f5; padding: 10px 20px; display: inline-block; border-radius: 4px;'>" + token + "</p>"
                + "<p>Mã bảo mật này sẽ <b>hết hạn trong 10 phút</b>.</p>"
                + "<p>Nếu bạn không thực hiện yêu cầu này, vui lòng bỏ qua email này để đảm bảo an toàn.</p>"
                + "<br/>"
                + "<p>Trân trọng,<br/>Đội ngũ Holiday Fashion</p>";
        sendHtmlEmailWithRetry(toEmail, "👗 Đặt lại mật khẩu tài khoản mua sắm của bạn", content, "RESET PASSWORD OTP", token, onFailure);
    }

    @Override
    @Async
    public void send2FAEmail(String toEmail, String otpCode, Runnable onFailure) {
        String content = "<h3>Xin chào,</h3>"
                + "<p>Hệ thống vừa nhận được yêu cầu đăng nhập vào tài khoản quản trị của bạn.</p>"
                + "<p>Vui lòng sử dụng mã bảo mật (OTP) dưới đây để hoàn tất bước đăng nhập:</p>"
                + "<p style='font-size: 24px; letter-spacing: 5px; font-weight: bold; color: #1e88e5; background-color: #f5f5f5; padding: 10px 20px; display: inline-block; border-radius: 4px;'>" + otpCode + "</p>"
                + "<p>Mã OTP này sẽ <b>hết hạn trong 3 phút</b>.</p>"
                + "<p>Nếu bạn không thực hiện yêu cầu đăng nhập này, vui lòng báo cáo lại hoặc đổi mật khẩu ngay lập tức để đảm bảo an toàn.</p>"
                + "<br/>"
                + "<p>Trân trọng,<br/>Đội ngũ Holiday Fashion</p>";
        sendHtmlEmailWithRetry(toEmail, "🔒 Mã xác thực đăng nhập (OTP)", content, "2FA OTP", otpCode, onFailure);
    }

    @Override
    @Async
    public void sendVerificationEmail(String toEmail, String otpCode, Runnable onFailure) {
        String content = "<h3>Xin chào,</h3>"
                + "<p>Cảm ơn bạn đã đăng ký tài khoản tại <b>Holiday Fashion</b>.</p>"
                + "<p>Vui lòng nhập mã OTP dưới đây để xác minh địa chỉ email và kích hoạt tài khoản của bạn:</p>"
                + "<p style='font-size: 24px; letter-spacing: 5px; font-weight: bold; color: #1e88e5; background-color: #f5f5f5; padding: 10px 20px; display: inline-block; border-radius: 4px;'>" + otpCode + "</p>"
                + "<p>Mã xác minh này sẽ <b>hết hạn trong 10 phút</b>.</p>"
                + "<p>Nếu bạn không thực hiện đăng ký này, vui lòng bỏ qua email.</p>"
                + "<br/>"
                + "<p>Trân trọng,<br/>Đội ngũ Holiday Fashion</p>";
        sendHtmlEmailWithRetry(toEmail, "✉️ Xác minh email đăng ký tài khoản Holiday Fashion", content, "VERIFY EMAIL OTP", otpCode, onFailure);
    }

    private void sendHtmlEmailWithRetry(
            String toEmail,
            String subject,
            String htmlContent,
            String logTag,
            String otpCode,
            Runnable onFailure) {
        if (isDefaultConfig()) {
            log.warn("BỎ QUA GỬI EMAIL [{}]: Chưa cấu hình MAIL_PASSWORD. OTP cho {}: {}", logTag, toEmail, otpCode);
            return;
        }

        long backoffMs = INITIAL_BACKOFF_MS;
        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try {
                MimeMessage message = mailSender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

                helper.setFrom(fromEmail, fromName);
                helper.setTo(toEmail);
                helper.setSubject(subject);
                helper.setText(htmlContent, true);

                log.info(">>> [{}] Gửi OTP cho {} (attempt {}/{})", logTag, toEmail, attempt, MAX_RETRIES);
                mailSender.send(message);
                log.info("{} email successfully sent to {}", logTag, toEmail);
                return;
            } catch (MailAuthenticationException e) {
                log.error("Lỗi xác thực Email Server [{}]: {}", logTag, e.getMessage());
                break; // Auth error is non-retryable
            } catch (Exception e) {
                boolean rateLimited = isResendRateLimitOrQuotaError(e);
                log.warn("Gửi {} tới {} thất bại (lần {}/{}){}: {}",
                        logTag, toEmail, attempt, MAX_RETRIES, rateLimited ? " [Resend 429/Quota]" : "", e.getMessage());
                if (attempt < MAX_RETRIES) {
                    try {
                        Thread.sleep(backoffMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                    backoffMs *= 2;
                }
            }
        }

        log.error("Không thể gửi {} tới {} sau {} lần thử. Tiến hành hoàn tác cooldown/bộ đếm.", logTag, toEmail, MAX_RETRIES);
        if (onFailure != null) {
            try {
                onFailure.run();
            } catch (Exception rollbackEx) {
                log.error("Lỗi khi hoàn tác trạng thái OTP sau khi gửi mail thất bại: {}", rollbackEx.getMessage());
            }
        }
    }

    private boolean isResendRateLimitOrQuotaError(Throwable ex) {
        if (ex == null) return false;
        String msg = ex.getMessage() != null ? ex.getMessage().toLowerCase() : "";
        if (msg.contains("429") || msg.contains("rate limit") || msg.contains("quota") || msg.contains("too many")) {
            return true;
        }
        return ex instanceof MailSendException && isResendRateLimitOrQuotaError(ex.getCause());
    }

    @Override
    @Async
    public void sendNewStaffEmail(String toEmail, String fullName, String rawPassword) {
        if (isDefaultConfig()) {
            log.warn("BỎ QUA GỬI EMAIL: Chưa cấu hình MAIL_PASSWORD. Mật khẩu cho {} là: {}", toEmail, rawPassword);
            return;
        }
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(fromEmail, fromName);
            helper.setTo(toEmail);
            helper.setSubject("🎉 Chào mừng bạn gia nhập đội ngũ Holiday Fashion!");

            String content = "<h3>Xin chào " + (fullName != null ? fullName : "") + ",</h3>"
                    + "<p>Tài khoản nhân viên của bạn trên hệ thống quản trị <b>Holiday Fashion</b> đã được khởi tạo thành công.</p>"
                    + "<p>Dưới đây là thông tin đăng nhập tạm thời của bạn:</p>"
                    + "<ul>"
                    + "<li><b>Email đăng nhập:</b> " + toEmail + "</li>"
                    + "<li><b>Mật khẩu tạm thời:</b> <span style='font-size: 16px; font-weight: bold; color: #d32f2f;'>" + rawPassword + "</span></li>"
                    + "</ul>"
                    + "<p><i>Lưu ý: Để đảm bảo an toàn, vui lòng đăng nhập và <b>đổi mật khẩu ngay lập tức</b> trong lần đăng nhập đầu tiên.</i></p>"
                    + "<br/>"
                    + "<p>Trân trọng,<br/>Đội ngũ Holiday Fashion</p>";

            helper.setText(content, true);

            mailSender.send(message);
            log.info("New staff email successfully sent to {}", toEmail);

        } catch (Exception e) {
            log.error("Failed to send new staff email to {}: {}", toEmail, e.getMessage());
        }
    }
}

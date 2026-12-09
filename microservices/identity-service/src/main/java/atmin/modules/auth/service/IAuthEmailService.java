package atmin.modules.auth.service;

public interface IAuthEmailService {
    void sendResetPasswordEmail(String toEmail, String resetToken, Runnable onFailure);
    void send2FAEmail(String toEmail, String otpCode, Runnable onFailure);
    void sendVerificationEmail(String toEmail, String otpCode, Runnable onFailure);
    void sendNewStaffEmail(String toEmail, String fullName, String rawPassword);
}

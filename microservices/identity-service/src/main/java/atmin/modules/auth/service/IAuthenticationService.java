package atmin.modules.auth.service;

import atmin.modules.auth.dto.*;
import atmin.modules.user.dto.ChangePasswordRequest;

public interface IAuthenticationService {
    AuthResponse register(RegisterRequest request, String clientIp);
    AuthResponse verifyEmail(VerifyEmailRequest request);
    void resendVerification(ResendVerificationRequest request, String clientIp);
    AuthResponse login(LoginRequest request, String clientIp);
    void logout(String authHeader, String refreshToken);
    void changePassword(String email, ChangePasswordRequest request);
    void forgotPassword(ForgotPasswordRequest request, String clientIp);
    void resetPassword(ResetPasswordRequest request);
    AuthResponse registerAgent(AgentRegisterRequest request);
}

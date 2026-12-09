package atmin.modules.auth.controller;

import atmin.common.exception.UnauthorizedException;
import atmin.common.response.ApiResponse;
import atmin.modules.auth.dto.*;
import atmin.modules.auth.service.IAuthenticationService;
import atmin.modules.auth.service.IOAuth2Service;
import atmin.modules.auth.service.ITokenManagementService;
import atmin.modules.auth.service.ITwoFactorAuthService;
import atmin.modules.user.dto.ChangePasswordRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final IAuthenticationService authService;
    private final IOAuth2Service oauth2Service;
    private final ITokenManagementService tokenService;
    private final ITwoFactorAuthService twoFactorService;

    @Value("${app.cookie.secure:false}")
    private boolean cookieSecure;

    @Value("${app.security.trust-proxy-headers:false}")
    private boolean trustProxyHeaders;

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthResponse>> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest) {
        AuthResponse authResponse = authService.register(request, extractClientIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Đăng ký thành công. Vui lòng kiểm tra email để nhập mã xác minh.", authResponse));
    }

    @PostMapping("/verify-email")
    public ResponseEntity<ApiResponse<AuthResponse>> verifyEmail(
            @Valid @RequestBody VerifyEmailRequest request,
            HttpServletResponse response) {
        AuthResponse authResponse = authService.verifyEmail(request);
        attachRefreshCookieAndSanitize(response, authResponse);
        return ResponseEntity.ok(ApiResponse.success("Xác minh email thành công", authResponse));
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<ApiResponse<Void>> resendVerification(
            @Valid @RequestBody ResendVerificationRequest request,
            HttpServletRequest httpRequest) {
        authService.resendVerification(request, extractClientIp(httpRequest));
        return ResponseEntity.ok(ApiResponse.success("Mã xác minh mới đã được gửi vào email của bạn", null));
    }

    @PostMapping("/register/agent")
    public ResponseEntity<ApiResponse<AuthResponse>> registerAgent(
            @Valid @RequestBody AgentRegisterRequest request,
            HttpServletResponse response) {
        AuthResponse authResponse = authService.registerAgent(request);
        attachRefreshCookieAndSanitize(response, authResponse);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("Đăng ký hồ sơ đại lý thành công. Đang chờ xét duyệt.", authResponse));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthResponse>> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse response) {
        AuthResponse authResponse = authService.login(request, extractClientIp(httpRequest));
        attachRefreshCookieAndSanitize(response, authResponse);
        return ResponseEntity.ok(ApiResponse.success("Đăng nhập thành công", authResponse));
    }

    @PostMapping("/google")
    public ResponseEntity<ApiResponse<AuthResponse>> loginWithGoogle(
            @Valid @RequestBody GoogleLoginRequest request,
            HttpServletResponse response) {
        AuthResponse authResponse = oauth2Service.loginWithGoogle(request);
        attachRefreshCookieAndSanitize(response, authResponse);
        return ResponseEntity.ok(ApiResponse.success("Đăng nhập Google thành công", authResponse));
    }

    @PostMapping("/verify-2fa")
    public ResponseEntity<ApiResponse<AuthResponse>> verify2fa(
            @Valid @RequestBody Verify2FARequest request,
            HttpServletResponse response) {
        AuthResponse authResponse = twoFactorService.verify2fa(request);
        attachRefreshCookieAndSanitize(response, authResponse);
        return ResponseEntity.ok(ApiResponse.success("Xác thực 2 bước thành công", authResponse));
    }

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<AuthResponse>> refresh(
            @CookieValue(value = "refreshToken", required = false) String refreshTokenCookie,
            @RequestBody(required = false) RefreshTokenRequest request,
            HttpServletResponse response) {
        String token = refreshTokenCookie != null ? refreshTokenCookie : (request != null ? request.getRefreshToken() : null);
        if (token == null || token.isEmpty()) {
            throw new UnauthorizedException("Không tìm thấy Refresh Token");
        }
        AuthResponse authResponse = tokenService.refresh(token);
        attachRefreshCookieAndSanitize(response, authResponse);
        return ResponseEntity.ok(ApiResponse.success("Làm mới token thành công", authResponse));
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @CookieValue(value = "refreshToken", required = false) String refreshTokenCookie,
            HttpServletResponse response) {
        authService.logout(authHeader, refreshTokenCookie);
        clearRefreshTokenCookie(response);
        return ResponseEntity.ok(ApiResponse.success("Đăng xuất thành công", null));
    }

    @PostMapping("/change-password")
    public ResponseEntity<ApiResponse<Void>> changePassword(
            @AuthenticationPrincipal UserDetails userDetails,
            @Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(userDetails.getUsername(), request);
        return ResponseEntity.ok(ApiResponse.success("Đổi mật khẩu thành công", null));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<ApiResponse<Void>> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request,
            HttpServletRequest httpRequest) {
        authService.forgotPassword(request, extractClientIp(httpRequest));
        return ResponseEntity.ok(ApiResponse.success("Mã khôi phục đã được gửi vào email của bạn", null));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<ApiResponse<Void>> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
        return ResponseEntity.ok(ApiResponse.success("Đặt lại mật khẩu thành công", null));
    }

    private void attachRefreshCookieAndSanitize(HttpServletResponse response, AuthResponse authResponse) {
        if (authResponse != null && authResponse.getRefreshToken() != null) {
            ResponseCookie cookie = ResponseCookie.from("refreshToken", authResponse.getRefreshToken())
                    .httpOnly(true)
                    .secure(cookieSecure)
                    .path("/api/v1/auth")
                    .maxAge(7 * 24 * 60 * 60)
                    .sameSite("Strict")
                    .build();
            response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
            authResponse.setRefreshToken(null);
        }
    }

    private void clearRefreshTokenCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from("refreshToken", "")
                .httpOnly(true)
                .secure(cookieSecure)
                .path("/api/v1/auth")
                .maxAge(0)
                .sameSite("Strict")
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private String extractClientIp(HttpServletRequest request) {
        if (trustProxyHeaders) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
            String realIp = request.getHeader("X-Real-IP");
            if (realIp != null && !realIp.isBlank()) {
                return realIp.trim();
            }
        }
        return request.getRemoteAddr();
    }
}

package atmin.modules.auth.service;

import atmin.common.exception.ResourceNotFoundException;
import atmin.common.exception.UnauthorizedException;
import atmin.modules.auth.dto.AuthResponse;
import atmin.modules.auth.dto.Verify2FARequest;
import atmin.modules.user.entity.User;
import atmin.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class TwoFactorAuthServiceImpl implements ITwoFactorAuthService {

    private static final Duration OTP_TTL = Duration.ofMinutes(3);
    private static final int MAX_VERIFY_ATTEMPTS = 5;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private static final String OTP_PREFIX = "OTP:";
    private static final String ATTEMPTS_PREFIX = "OTP_ATTEMPTS:";
    private static final String CHALLENGE_PREFIX = "OTP_CHALLENGE:";

    private final StringRedisTemplate stringRedisTemplate;
    private final IAuthEmailService emailService;
    private final UserRepository userRepository;
    private final ITokenManagementService tokenManagementService;

    @Override
    public AuthResponse send2FACode(User user) {
        String email = user.getEmail();
        String key = OTP_PREFIX + email;
        Long expireTime = stringRedisTemplate.getExpire(key, TimeUnit.SECONDS);

        if (expireTime != null && expireTime > 120) {
            throw new IllegalArgumentException("Vui lòng đợi 60 giây trước khi yêu cầu gửi lại mã OTP mới.");
        }

        String challengeId = UUID.randomUUID().toString();
        String challengeKey = CHALLENGE_PREFIX + challengeId;
        String otpCode = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));

        stringRedisTemplate.opsForValue().set(key, otpCode, OTP_TTL);
        stringRedisTemplate.opsForValue().set(challengeKey, email, OTP_TTL);
        stringRedisTemplate.delete(ATTEMPTS_PREFIX + email);

        emailService.send2FAEmail(email, otpCode, () -> {
            stringRedisTemplate.delete(key);
            stringRedisTemplate.delete(challengeKey);
        });

        String roleName = AuthResponse.UserInfo.resolvePrimaryRole(user);

        return AuthResponse.builder()
                .require2fa(true)
                .challengeId(challengeId)
                .user(AuthResponse.UserInfo.builder()
                        .email(email)
                        .role(roleName)
                        .build())
                .build();
    }

    @Override
    public AuthResponse verify2fa(Verify2FARequest request) {
        String email = request.getEmail();
        if (request.getChallengeId() == null || request.getChallengeId().isBlank()) {
            throw new UnauthorizedException("Thiếu mã phiên xác thực 2FA (challengeId). Vui lòng đăng nhập lại.");
        }

        String challengeKey = CHALLENGE_PREFIX + request.getChallengeId();
        String challengeEmail = stringRedisTemplate.opsForValue().get(challengeKey);
        if (challengeEmail == null || !challengeEmail.equalsIgnoreCase(email)) {
            throw new UnauthorizedException("Phiên xác thực 2FA không hợp lệ hoặc đã hết hạn. Vui lòng đăng nhập lại.");
        }

        String key = OTP_PREFIX + email;
        String attemptsKey = ATTEMPTS_PREFIX + email;
        String savedOtp = stringRedisTemplate.opsForValue().get(key);

        if (savedOtp == null || !savedOtp.equals(request.getOtpCode())) {
            if (savedOtp == null) {
                throw new UnauthorizedException("OTP_EXPIRED: Mã OTP đã hết hạn hoặc bị hủy. Vui lòng yêu cầu mã mới.");
            }
            Long attemptCount = stringRedisTemplate.opsForValue().increment(attemptsKey);
            if (attemptCount != null && attemptCount == 1) {
                stringRedisTemplate.expire(attemptsKey, OTP_TTL);
            }
            if (attemptCount != null && attemptCount >= MAX_VERIFY_ATTEMPTS) {
                stringRedisTemplate.delete(key);
                stringRedisTemplate.delete(attemptsKey);
                stringRedisTemplate.delete(challengeKey);
                throw new UnauthorizedException("OTP_MAX_ATTEMPTS: Bạn đã nhập sai OTP quá 5 lần. Vui lòng đăng nhập lại để nhận mã mới.");
            }
            throw new UnauthorizedException("Mã OTP không chính xác hoặc đã hết hạn");
        }

        stringRedisTemplate.delete(key);
        stringRedisTemplate.delete(attemptsKey);
        stringRedisTemplate.delete(challengeKey);

        User user = userRepository.findByEmailAndDeletedAtIsNull(email)
                .orElseThrow(() -> new ResourceNotFoundException("User", "email", email));

        return tokenManagementService.buildAuthResponse(user, true);
    }
}

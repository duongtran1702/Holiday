package atmin.modules.auth.service;

import atmin.common.exception.DuplicateResourceException;
import atmin.common.exception.ResourceNotFoundException;
import atmin.common.exception.UnauthorizedException;
import atmin.modules.auth.dto.*;
import atmin.modules.auth.redis.PendingRegistrationRedis;
import atmin.modules.user.dto.ChangePasswordRequest;
import atmin.modules.user.entity.AgentProfile;
import atmin.modules.user.entity.AgentStatus;
import atmin.modules.user.entity.Role;
import atmin.modules.user.entity.User;
import atmin.modules.user.repository.AgentProfileRepository;
import atmin.modules.user.repository.RoleRepository;
import atmin.modules.user.repository.UserRepository;
import io.jsonwebtoken.JwtException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthenticationServiceImpl implements IAuthenticationService {

    private static final Duration OTP_TTL = Duration.ofMinutes(10);
    private static final Duration ONE_HOUR = Duration.ofHours(1);
    private static final long OTP_RESEND_COOLDOWN_THRESHOLD_SECONDS = 540; // 10m - 60s
    private static final int MAX_OTP_ATTEMPTS = 5;
    private static final int MAX_OTP_HOURLY_ATTEMPTS = 15;
    private static final int MAX_OTP_SENDS_PER_HOUR = 5;
    private static final int MAX_IP_REQUESTS_PER_HOUR = 10;
    private static final int MAX_LOGIN_ATTEMPTS_PER_IP = 3;
    private static final int MAX_LOGIN_GLOBAL_ATTEMPTS_PER_HOUR = 20;
    private static final Duration LOGIN_LOCK_TTL = Duration.ofMinutes(15);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private static final String PENDING_REG_PREFIX = "PENDING_REG:";
    private static final String VERIFY_OTP_PREFIX = "VERIFY_EMAIL:";
    private static final String VERIFY_ATTEMPTS_PREFIX = "VERIFY_EMAIL_ATTEMPTS:";
    private static final String RESET_OTP_PREFIX = "RESET_OTP:";
    private static final String RESET_ATTEMPTS_PREFIX = "RESET_OTP_ATTEMPTS:";
    private static final String OTP_HOURLY_SEND_PREFIX = "OTP_HOURLY_SEND:";
    private static final String OTP_HOURLY_ATTEMPTS_PREFIX = "OTP_HOURLY_ATTEMPTS:";
    private static final String IP_RATE_PREFIX = "IP_RATE:";
    private static final String LOGIN_ATTEMPTS_PREFIX = "LOGIN_ATTEMPTS:";
    private static final String LOGIN_GLOBAL_ATTEMPTS_PREFIX = "LOGIN_GLOBAL_ATTEMPTS:";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final AgentProfileRepository agentProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final ITokenManagementService tokenManagementService;
    private final ITwoFactorAuthService twoFactorAuthService;
    private final IAuthEmailService emailService;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    @Override
    public AuthResponse register(RegisterRequest request, String clientIp) {
        if (request == null) {
            throw new IllegalArgumentException("Dữ liệu đăng ký không được để trống");
        }
        // Validate duplicates before rate limiting / sending email
        if (userRepository.existsByEmailAndDeletedAtIsNull(request.getEmail())) {
            throw new DuplicateResourceException("Email đã tồn tại trong hệ thống: " + request.getEmail());
        }
        if (request.getPhone() != null && userRepository.existsByPhoneNumberAndDeletedAtIsNull(request.getPhone())) {
            throw new DuplicateResourceException("Số điện thoại đã được sử dụng: " + request.getPhone());
        }

        enforceIpRateLimit("register", clientIp);

        PendingRegistrationRedis pending = PendingRegistrationRedis.builder()
                .email(request.getEmail())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .fullName(request.getFullName())
                .phoneNumber(request.getPhone())
                .build();

        String pendingKey = PENDING_REG_PREFIX + request.getEmail();
        stringRedisTemplate.opsForValue().set(pendingKey, objectMapper.writeValueAsString(pending), OTP_TTL);

        String targetEmail = request.getEmail();
        issueOtp(VERIFY_OTP_PREFIX, VERIFY_ATTEMPTS_PREFIX, targetEmail,
                (otp, onFailure) -> emailService.sendVerificationEmail(targetEmail, otp, onFailure));

        return AuthResponse.builder()
                .accessToken(null)
                .refreshToken(null)
                .user(AuthResponse.UserInfo.builder()
                        .email(request.getEmail())
                        .fullName(request.getFullName())
                        .phone(request.getPhone())
                        .status("pending_verification")
                        .build())
                .require2fa(false)
                .build();
    }

    @Override
    @Transactional
    public AuthResponse verifyEmail(VerifyEmailRequest request) {
        String pendingKey = PENDING_REG_PREFIX + request.getEmail();
        String pendingJson = stringRedisTemplate.opsForValue().get(pendingKey);
        if (pendingJson == null) {
            throw new IllegalArgumentException("Phiên đăng ký đã hết hạn hoặc không tồn tại. Vui lòng đăng ký lại.");
        }

        verifyOtp(VERIFY_OTP_PREFIX, VERIFY_ATTEMPTS_PREFIX, request.getEmail(), request.getOtpCode());

        PendingRegistrationRedis pending = objectMapper.readValue(pendingJson, PendingRegistrationRedis.class);

        if (userRepository.existsByEmailAndDeletedAtIsNull(pending.getEmail())) {
            stringRedisTemplate.delete(pendingKey);
            throw new DuplicateResourceException("Email đã tồn tại trong hệ thống: " + pending.getEmail());
        }
        if (pending.getPhoneNumber() != null && userRepository.existsByPhoneNumberAndDeletedAtIsNull(pending.getPhoneNumber())) {
            stringRedisTemplate.delete(pendingKey);
            throw new DuplicateResourceException("Số điện thoại đã được sử dụng: " + pending.getPhoneNumber());
        }

        Role customerRole = roleRepository.findByNameAndDeletedAtIsNull("CUSTOMER")
                .orElseGet(() -> roleRepository.save(Role.builder().name("CUSTOMER").build()));

        User newUser = User.builder()
                .email(pending.getEmail())
                .password(pending.getPasswordHash())
                .fullName(pending.getFullName())
                .phoneNumber(pending.getPhoneNumber())
                .status("active")
                .isEnabled(true)
                .roles(Set.of(customerRole))
                .build();

        newUser = userRepository.save(newUser);
        stringRedisTemplate.delete(pendingKey);

        return tokenManagementService.buildAuthResponse(newUser, true);
    }

    @Override
    public void resendVerification(ResendVerificationRequest request, String clientIp) {
        if (userRepository.existsByEmailAndDeletedAtIsNull(request.getEmail())) {
            throw new IllegalArgumentException("Tài khoản này đã tồn tại và được kích hoạt trước đó.");
        }
        String pendingKey = PENDING_REG_PREFIX + request.getEmail();
        if (Boolean.FALSE.equals(stringRedisTemplate.hasKey(pendingKey))) {
            throw new IllegalArgumentException("Phiên đăng ký đã hết hạn hoặc không tồn tại. Vui lòng đăng ký lại.");
        }

        enforceIpRateLimit("resend", clientIp);

        stringRedisTemplate.expire(pendingKey, OTP_TTL);
        issueOtp(VERIFY_OTP_PREFIX, VERIFY_ATTEMPTS_PREFIX, request.getEmail(),
                (otp, onFailure) -> emailService.sendVerificationEmail(request.getEmail(), otp, onFailure));
    }

    @Override
    @Transactional
    public AuthResponse registerAgent(AgentRegisterRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Dữ liệu đăng ký không được để trống");
        }
        if (userRepository.existsByEmailAndDeletedAtIsNull(request.getEmail())) {
            throw new DuplicateResourceException("Email đã tồn tại trong hệ thống: " + request.getEmail());
        }
        if (request.getPhone() != null && userRepository.existsByPhoneNumberAndDeletedAtIsNull(request.getPhone())) {
            throw new DuplicateResourceException("Số điện thoại đã được sử dụng: " + request.getPhone());
        }

        Role agentRole = roleRepository.findByNameAndDeletedAtIsNull("AGENT")
                .orElseGet(() -> roleRepository.save(Role.builder().name("AGENT").build()));

        User newUser = User.builder()
                .email(request.getEmail())
                .password(passwordEncoder.encode(request.getPassword()))
                .fullName(request.getName())
                .phoneNumber(request.getPhone())
                .status("pending")
                .isEnabled(false)
                .roles(Set.of(agentRole))
                .build();

        userRepository.save(newUser);

        AgentProfile agentProfile = AgentProfile.builder()
                .userId(newUser.getId())
                .businessName(request.getBusiness())
                .taxCode(request.getTax())
                .businessAddress(request.getAddress())
                .status(AgentStatus.PENDING)
                .build();

        agentProfileRepository.save(agentProfile);

        return AuthResponse.builder()
                .accessToken(null)
                .refreshToken(null)
                .user(AuthResponse.UserInfo.fromUser(newUser))
                .require2fa(false)
                .build();
    }

    @Override
    public AuthResponse login(LoginRequest request, String clientIp) {
        String email = request.getEmail();
        String normalizedIp = normalizeIp(clientIp);
        String loginAttemptsKey = LOGIN_ATTEMPTS_PREFIX + email + ":" + normalizedIp;
        String globalAttemptsKey = LOGIN_GLOBAL_ATTEMPTS_PREFIX + email;

        String globalVal = stringRedisTemplate.opsForValue().get(globalAttemptsKey);
        if (globalVal != null && Integer.parseInt(globalVal) >= MAX_LOGIN_GLOBAL_ATTEMPTS_PER_HOUR) {
            throw new UnauthorizedException("ACCOUNT_LOCKED_3_ATTEMPTS: Tài khoản tạm khóa đăng nhập mật khẩu do có quá nhiều lần thử sai. Vui lòng đặt lại mật khẩu.");
        }

        String attemptsVal = stringRedisTemplate.opsForValue().get(loginAttemptsKey);
        if (attemptsVal != null && Integer.parseInt(attemptsVal) >= MAX_LOGIN_ATTEMPTS_PER_IP) {
            throw new UnauthorizedException("ACCOUNT_LOCKED_3_ATTEMPTS: Bạn đã nhập sai mật khẩu quá 3 lần trên thiết bị này. Vui lòng đặt lại mật khẩu.");
        }

        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(email, request.getPassword())
            );
        } catch (DisabledException | LockedException e) {
            throw new UnauthorizedException("Tài khoản của bạn chưa được kích hoạt hoặc đã bị khóa.");
        } catch (AuthenticationException e) {
            log.error("Login failed for user {} from IP {}: {}", email, normalizedIp, e.getMessage());

            Long globalAttempts = atomicIncrementWithExpire(globalAttemptsKey, ONE_HOUR);
            Long ipAttempts = atomicIncrementWithExpire(loginAttemptsKey, LOGIN_LOCK_TTL);

            if (globalAttempts != null && globalAttempts >= MAX_LOGIN_GLOBAL_ATTEMPTS_PER_HOUR) {
                throw new UnauthorizedException("ACCOUNT_LOCKED_3_ATTEMPTS: Tài khoản tạm khóa đăng nhập mật khẩu do có quá nhiều lần thử sai. Vui lòng đặt lại mật khẩu.");
            }
            if (ipAttempts != null && ipAttempts >= MAX_LOGIN_ATTEMPTS_PER_IP) {
                throw new UnauthorizedException("ACCOUNT_LOCKED_3_ATTEMPTS: Bạn đã nhập sai mật khẩu 3 lần trên thiết bị này. Vui lòng đặt lại mật khẩu.");
            }
            long remaining = ipAttempts == null ? MAX_LOGIN_ATTEMPTS_PER_IP - 1 : Math.max(0, MAX_LOGIN_ATTEMPTS_PER_IP - ipAttempts);
            throw new UnauthorizedException("Email hoặc mật khẩu không chính xác. Còn " + remaining + " lần thử.");
        }

        stringRedisTemplate.delete(loginAttemptsKey);
        stringRedisTemplate.delete(globalAttemptsKey);

        User user = (User) authentication.getPrincipal();
        if (user == null) {
            throw new UnauthorizedException("Phiên đăng nhập không hợp lệ.");
        }
        log.info("Người dùng {} ({}) đăng nhập thành công", user.getFullName(), email);

        boolean require2fa = user.getRoles().stream()
                .anyMatch(r -> AuthResponse.UserInfo.isAdministrativeRole(r.getName()));

        if ("customer".equalsIgnoreCase(request.getPortal()) && require2fa) {
            throw new UnauthorizedException("Tài khoản quản trị không được đăng nhập tại đây.");
        }
        if ("admin".equalsIgnoreCase(request.getPortal()) && !require2fa) {
            throw new UnauthorizedException("Bạn không có quyền truy cập trang quản trị.");
        }

        if (require2fa) {
            return twoFactorAuthService.send2FACode(user);
        }

        return tokenManagementService.buildAuthResponse(user, true);
    }

    @Override
    @Transactional
    public void logout(String authHeader, String refreshToken) {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            throw new JwtException("Chưa xác thực quyền truy cập");
        }
        String token = authHeader.substring(7);
        tokenManagementService.blacklistToken(token);
        tokenManagementService.revokeRefreshToken(refreshToken);
    }

    @Override
    @Transactional
    public void changePassword(String email, ChangePasswordRequest request) {
        User user = userRepository.findByEmailAndDeletedAtIsNull(email)
                .orElseThrow(() -> new ResourceNotFoundException("User", "email", email));

        if (!passwordEncoder.matches(request.getOldPassword(), user.getPassword())) {
            throw new IllegalArgumentException("Mật khẩu cũ không chính xác!");
        }

        if (request.getOldPassword().equals(request.getNewPassword())) {
            throw new IllegalArgumentException("Mật khẩu mới phải khác mật khẩu hiện tại!");
        }

        if (!request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new IllegalArgumentException("Xác nhận mật khẩu không khớp!");
        }

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        user.setPasswordChangedAt(LocalDateTime.now());
        userRepository.save(user);

        tokenManagementService.revokeAllUserTokens(user);
    }

    @Override
    public void forgotPassword(ForgotPasswordRequest request, String clientIp) {
        User user = userRepository.findByEmailAndDeletedAtIsNull(request.getEmail())
                .orElseThrow(() -> new ResourceNotFoundException("User", "email", request.getEmail()));

        enforceIpRateLimit("forgot", clientIp);

        issueOtp(RESET_OTP_PREFIX, RESET_ATTEMPTS_PREFIX, user.getEmail(),
                (otp, onFailure) -> emailService.sendResetPasswordEmail(user.getEmail(), otp, onFailure));
    }

    @Override
    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        User user = userRepository.findByEmailAndDeletedAtIsNull(request.getEmail())
                .orElseThrow(() -> new ResourceNotFoundException("User", "email", request.getEmail()));

        if (!request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new IllegalArgumentException("Xác nhận mật khẩu không khớp!");
        }

        verifyOtp(RESET_OTP_PREFIX, RESET_ATTEMPTS_PREFIX, request.getEmail(), request.getToken());

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        user.setResetToken(null);
        user.setResetTokenExpiry(null);
        user.setPasswordChangedAt(LocalDateTime.now());
        userRepository.save(user);

        Set<String> attemptKeys = stringRedisTemplate.keys(LOGIN_ATTEMPTS_PREFIX + request.getEmail() + ":*");
        if (attemptKeys != null && !attemptKeys.isEmpty()) {
            stringRedisTemplate.delete(attemptKeys);
        }
        stringRedisTemplate.delete(LOGIN_GLOBAL_ATTEMPTS_PREFIX + request.getEmail());
        tokenManagementService.revokeAllUserTokens(user);
    }

    private void issueOtp(
            String otpPrefix,
            String attemptsPrefix,
            String email,
            BiConsumer<String, Runnable> emailSender) {
        String key = otpPrefix + email;
        Long expireTime = stringRedisTemplate.getExpire(key, TimeUnit.SECONDS);

        if (expireTime != null && expireTime > OTP_RESEND_COOLDOWN_THRESHOLD_SECONDS) {
            throw new IllegalArgumentException("Vui lòng đợi 60 giây trước khi yêu cầu gửi lại mã mới.");
        }

        String hourlySendKey = OTP_HOURLY_SEND_PREFIX + otpPrefix + email;
        Long hourlySends = atomicIncrementWithExpire(hourlySendKey, ONE_HOUR);
        if (hourlySends != null && hourlySends > MAX_OTP_SENDS_PER_HOUR) {
            stringRedisTemplate.opsForValue().decrement(hourlySendKey);
            throw new IllegalArgumentException("Bạn đã yêu cầu gửi mã quá 5 lần trong 1 giờ. Vui lòng thử lại sau ít phút.");
        }

        String otpCode = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        stringRedisTemplate.opsForValue().set(key, otpCode, OTP_TTL);
        stringRedisTemplate.delete(attemptsPrefix + email);

        Runnable onFailure = () -> {
            stringRedisTemplate.delete(key);
            Long remaining = stringRedisTemplate.opsForValue().decrement(hourlySendKey);
            if (remaining != null && remaining <= 0) {
                stringRedisTemplate.delete(hourlySendKey);
            }
        };

        emailSender.accept(otpCode, onFailure);
    }

    private void verifyOtp(String otpPrefix, String attemptsPrefix, String email, String inputOtp) {
        String hourlyAttemptsKey = OTP_HOURLY_ATTEMPTS_PREFIX + otpPrefix + email;
        String hourlyVal = stringRedisTemplate.opsForValue().get(hourlyAttemptsKey);
        if (hourlyVal != null && Integer.parseInt(hourlyVal) >= MAX_OTP_HOURLY_ATTEMPTS) {
            throw new UnauthorizedException("OTP_MAX_ATTEMPTS: Bạn đã nhập sai OTP quá nhiều lần trong 1 giờ. Vui lòng thử lại sau.");
        }

        String key = otpPrefix + email;
        String attemptsKey = attemptsPrefix + email;
        String savedOtp = stringRedisTemplate.opsForValue().get(key);

        if (savedOtp == null || !savedOtp.equals(inputOtp)) {
            if (savedOtp == null) {
                throw new UnauthorizedException("OTP_EXPIRED: Mã xác nhận không tồn tại hoặc đã hết hạn. Vui lòng yêu cầu mã mới.");
            }
            atomicIncrementWithExpire(hourlyAttemptsKey, ONE_HOUR);
            Long attemptCount = atomicIncrementWithExpire(attemptsKey, OTP_TTL);
            if (attemptCount != null && attemptCount >= MAX_OTP_ATTEMPTS) {
                stringRedisTemplate.delete(key);
                stringRedisTemplate.delete(attemptsKey);
                throw new UnauthorizedException("OTP_MAX_ATTEMPTS: Bạn đã nhập sai mã OTP quá 5 lần. Vui lòng yêu cầu mã mới.");
            }
            long remaining = attemptCount == null ? MAX_OTP_ATTEMPTS - 1 : Math.max(0, MAX_OTP_ATTEMPTS - attemptCount);
            throw new UnauthorizedException("Mã xác nhận không chính xác. Còn " + remaining + " lần thử.");
        }

        stringRedisTemplate.delete(key);
        stringRedisTemplate.delete(attemptsKey);
        stringRedisTemplate.delete(hourlyAttemptsKey);
    }

    private void enforceIpRateLimit(String action, String clientIp) {
        String normalizedIp = normalizeIp(clientIp);
        String ipKey = IP_RATE_PREFIX + action + ":" + normalizedIp;
        Long count = atomicIncrementWithExpire(ipKey, ONE_HOUR);
        if (count != null && count > MAX_IP_REQUESTS_PER_HOUR) {
            throw new IllegalArgumentException("Hệ thống đang bận hoặc bạn thao tác quá nhanh từ thiết bị này. Vui lòng thử lại sau ít phút.");
        }
    }

    private Long atomicIncrementWithExpire(String key, Duration ttl) {
        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count != null && count == 1) {
            stringRedisTemplate.expire(key, ttl);
        }
        return count;
    }

    private String normalizeIp(String clientIp) {
        return (clientIp == null || clientIp.isBlank()) ? "unknown" : clientIp.trim();
    }
}

package atmin.modules.auth.service;

import atmin.common.exception.UnauthorizedException;
import atmin.core.security.jwt.JwtProperties;
import atmin.core.security.jwt.JwtProvider;
import atmin.modules.auth.dto.AuthResponse;
import atmin.modules.auth.redis.RefreshTokenRedis;
import atmin.modules.auth.repository.RefreshTokenRepository;
import atmin.modules.auth.repository.TokenBlacklistRepository;
import atmin.modules.user.entity.User;
import atmin.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class TokenManagementServiceImpl implements ITokenManagementService {

    private static final String REFRESH_GRACE_PREFIX = "refresh_grace:";
    private static final Duration REFRESH_GRACE_TTL = Duration.ofSeconds(15);

    private final JwtProvider jwtProvider;
    private final RefreshTokenRepository refreshTokenRepository;
    private final TokenBlacklistRepository tokenBlacklistRepository;
    private final JwtProperties jwtProperties;
    private final UserRepository userRepository;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    @Override
    public AuthResponse buildAuthResponse(User user, boolean skipRevokeAll) {
        String accessToken = jwtProvider.generateAccessToken(user);

        if (!skipRevokeAll) {
            revokeAllUserTokens(user);
        }

        String refreshTokenString = UUID.randomUUID().toString();
        long expiredAt = System.currentTimeMillis() + jwtProperties.getRefreshExpiration();

        RefreshTokenRedis refreshTokenRedis = RefreshTokenRedis.builder()
                .token(refreshTokenString)
                .username(user.getEmail())
                .expiredAt(expiredAt)
                .revoked(false)
                .build();

        refreshTokenRepository.save(refreshTokenRedis);

        AuthResponse.UserInfo userInfo = AuthResponse.UserInfo.fromUser(user);

        return AuthResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshTokenString)
                .user(userInfo)
                .build();
    }

    @Override
    public AuthResponse refresh(String refreshToken) {
        String graceKey = REFRESH_GRACE_PREFIX + refreshToken;
        String graceJson = stringRedisTemplate.opsForValue().get(graceKey);
        if (graceJson != null) {
            try {
                return objectMapper.readValue(graceJson, AuthResponse.class);
            } catch (Exception e) {
                log.warn("Failed to deserialize grace AuthResponse", e);
            }
        }

        RefreshTokenRedis tokenRedis = refreshTokenRepository.findByToken(refreshToken)
                .orElseThrow(() -> new UnauthorizedException("Refresh Token không hợp lệ hoặc không tồn tại"));

        // Detect Reuse Attack (after grace period has expired)
        if (tokenRedis.isRevoked()) {
            List<RefreshTokenRedis> activeTokens = refreshTokenRepository.findAllActiveByUsername(tokenRedis.getUsername());
            if (activeTokens != null && !activeTokens.isEmpty()) {
                activeTokens.forEach(t -> t.setRevoked(true));
                refreshTokenRepository.saveAll(activeTokens);
            }
            throw new UnauthorizedException("Phát hiện truy cập bất thường (Reuse Attack). Toàn bộ phiên đăng nhập đã bị hủy.");
        }

        if (tokenRedis.getExpiredAt() < System.currentTimeMillis()) {
            throw new UnauthorizedException("Refresh Token đã hết hạn, vui lòng đăng nhập lại");
        }

        User user = userRepository.findByEmailAndDeletedAtIsNull(tokenRedis.getUsername())
                .orElseThrow(() -> new UnauthorizedException("Tài khoản không tồn tại"));

        // Mark old token as revoked (kept until TTL for reuse attack detection)
        tokenRedis.setRevoked(true);
        refreshTokenRepository.save(tokenRedis);

        AuthResponse newResponse = buildAuthResponse(user, true);
        try {
            stringRedisTemplate.opsForValue().set(graceKey, objectMapper.writeValueAsString(newResponse), REFRESH_GRACE_TTL);
        } catch (Exception e) {
            log.warn("Failed to cache grace AuthResponse", e);
        }
        return newResponse;
    }

    @Override
    public void revokeRefreshToken(String refreshToken) {
        if (refreshToken != null && !refreshToken.isBlank()) {
            refreshTokenRepository.deleteByToken(refreshToken);
            stringRedisTemplate.delete(REFRESH_GRACE_PREFIX + refreshToken);
        }
    }

    @Override
    public void revokeAllUserTokens(User user) {
        List<RefreshTokenRedis> activeTokens = refreshTokenRepository.findAllActiveByUsername(user.getEmail());
        if (activeTokens != null && !activeTokens.isEmpty()) {
            activeTokens.forEach(t -> t.setRevoked(true));
            refreshTokenRepository.saveAll(activeTokens);
        }
    }

    @Override
    public void blacklistToken(String token) {
        Date expirationDate = jwtProvider.getExpirationDateFromToken(token);
        long expiryDurationMs = expirationDate.getTime() - System.currentTimeMillis();
        tokenBlacklistRepository.blacklistToken(token, expiryDurationMs);
    }
}

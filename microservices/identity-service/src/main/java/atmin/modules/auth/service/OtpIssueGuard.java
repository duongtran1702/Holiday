package atmin.modules.auth.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
public class OtpIssueGuard {

    static final Duration COOLDOWN_DURATION = Duration.ofSeconds(60);
    static final Duration ONE_HOUR = Duration.ofHours(1);
    static final int MAX_OTP_SENDS_PER_HOUR = 5;

    private static final String OTP_COOLDOWN_PREFIX = "OTP_COOLDOWN:";
    private static final String OTP_HOURLY_SEND_PREFIX = "OTP_HOURLY_SEND:";

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * Atomically acquires a 60s cooldown slot and 5/hour send quota for the given scope + email.
     * Returns a rollback callback to execute if email delivery fails.
     */
    public Runnable acquireSendSlot(String scopePrefix, String email) {
        String normalized = normalizeEmail(email);
        String cooldownKey = OTP_COOLDOWN_PREFIX + scopePrefix + normalized;

        Boolean acquired = stringRedisTemplate.opsForValue().setIfAbsent(cooldownKey, "1", COOLDOWN_DURATION);
        if (!Boolean.TRUE.equals(acquired)) {
            Long ttl = stringRedisTemplate.getExpire(cooldownKey, TimeUnit.SECONDS);
            long waitSeconds = (ttl != null && ttl > 0) ? ttl : COOLDOWN_DURATION.toSeconds();
            throw new IllegalArgumentException("Vui lòng đợi " + waitSeconds + " giây trước khi yêu cầu gửi lại mã mới.");
        }

        String hourlySendKey = OTP_HOURLY_SEND_PREFIX + scopePrefix + normalized;
        Long hourlySends = atomicIncrementWithExpire(hourlySendKey, ONE_HOUR);
        if (hourlySends != null && hourlySends > MAX_OTP_SENDS_PER_HOUR) {
            stringRedisTemplate.delete(cooldownKey);
            decrementOrDelete(hourlySendKey);
            throw new IllegalArgumentException("Bạn đã yêu cầu gửi mã quá 5 lần trong 1 giờ. Vui lòng thử lại sau ít phút.");
        }

        return () -> {
            stringRedisTemplate.delete(cooldownKey);
            decrementOrDelete(hourlySendKey);
        };
    }

    public Long atomicIncrementWithExpire(String key, Duration ttl) {
        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count != null && count == 1) {
            stringRedisTemplate.expire(key, ttl);
        }
        return count;
    }

    private void decrementOrDelete(String key) {
        Long remaining = stringRedisTemplate.opsForValue().decrement(key);
        if (remaining != null && remaining <= 0) {
            stringRedisTemplate.delete(key);
        }
    }

    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}

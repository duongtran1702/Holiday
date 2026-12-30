package atmin.modules.auth.service;

import atmin.modules.auth.dto.ForgotPasswordRequest;
import atmin.modules.user.entity.Role;
import atmin.modules.user.entity.User;
import atmin.modules.user.repository.RoleRepository;
import atmin.modules.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class OtpAntiSpamTest {

    @SuppressWarnings("unchecked")
    private static StringRedisTemplate mockAtomicRedis(ConcurrentHashMap<String, String> store) {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);

        when(valueOps.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            String val = inv.getArgument(1);
            return store.putIfAbsent(key, val) == null;
        });
        doAnswer(inv -> {
            store.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(valueOps).set(anyString(), anyString(), any(Duration.class));
        when(valueOps.get(anyString())).thenAnswer(inv -> store.get(inv.getArgument(0)));
        when(valueOps.increment(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            String next = store.compute(key, (k, v) -> String.valueOf((v == null ? 0L : Long.parseLong(v)) + 1L));
            return Long.parseLong(next);
        });
        when(valueOps.decrement(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            String next = store.compute(key, (k, v) -> String.valueOf((v == null ? 0L : Long.parseLong(v)) - 1L));
            return Long.parseLong(next);
        });
        when(redis.delete(anyString())).thenAnswer(inv -> store.remove(inv.getArgument(0)) != null);
        when(redis.getExpire(anyString(), any(TimeUnit.class))).thenReturn(45L);
        return redis;
    }

    @Test
    void concurrentAdmin2FASpamSendsOnlyOneEmail() throws Exception {
        ConcurrentHashMap<String, String> store = new ConcurrentHashMap<>();
        StringRedisTemplate redis = mockAtomicRedis(store);
        OtpIssueGuard guard = new OtpIssueGuard(redis);
        IAuthEmailService emailService = mock(IAuthEmailService.class);

        TwoFactorAuthServiceImpl twoFactorService = new TwoFactorAuthServiceImpl(
                redis, emailService, mock(UserRepository.class), mock(ITokenManagementService.class), guard);

        User admin = User.builder()
                .id("admin-1")
                .email("AtminNd1702@gmail.com")
                .roles(Set.of(Role.builder().name("ADMIN").build()))
                .build();

        int threads = 10;
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch doneGate = new CountDownLatch(threads);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger blocked = new AtomicInteger();

        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                pool.submit(() -> {
                    try {
                        startGate.await();
                        twoFactorService.send2FACode(admin);
                        successes.incrementAndGet();
                    } catch (IllegalArgumentException ex) {
                        blocked.incrementAndGet();
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    } finally {
                        doneGate.countDown();
                    }
                });
            }
            startGate.countDown();
            assertTrue(doneGate.await(5, TimeUnit.SECONDS));
        }

        assertEquals(1, successes.get());
        assertEquals(threads - 1, blocked.get());
        verify(emailService, times(1)).send2FAEmail(eq("AtminNd1702@gmail.com"), anyString(), any(Runnable.class));
    }

    @Test
    void admin2FAEnforcesHourlyCapAndRollsBackOnEmailFailure() {
        ConcurrentHashMap<String, String> store = new ConcurrentHashMap<>();
        StringRedisTemplate redis = mockAtomicRedis(store);
        OtpIssueGuard guard = new OtpIssueGuard(redis);
        IAuthEmailService emailService = mock(IAuthEmailService.class);

        AtomicReference<Runnable> lastOnFailure = new AtomicReference<>();
        doAnswer(inv -> {
            lastOnFailure.set(inv.getArgument(2));
            return null;
        }).when(emailService).send2FAEmail(anyString(), anyString(), any(Runnable.class));

        TwoFactorAuthServiceImpl twoFactorService = new TwoFactorAuthServiceImpl(
                redis, emailService, mock(UserRepository.class), mock(ITokenManagementService.class), guard);

        User admin = User.builder()
                .id("admin-1")
                .email("admin@holiday.com")
                .roles(Set.of(Role.builder().name("ADMIN").build()))
                .build();

        for (int i = 0; i < 5; i++) {
            store.remove("OTP_COOLDOWN:OTP:admin@holiday.com");
            twoFactorService.send2FACode(admin);
        }

        // Simulate failure on 5th email -> rolls back cooldown and hourly slot so 5th retry is allowed
        lastOnFailure.get().run();
        assertNull(store.get("OTP_COOLDOWN:OTP:admin@holiday.com"));
        twoFactorService.send2FACode(admin);

        // 6th send in the same hour is blocked even after cooldown expires
        store.remove("OTP_COOLDOWN:OTP:admin@holiday.com");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> twoFactorService.send2FACode(admin));
        assertTrue(ex.getMessage().contains("5 lần"));
    }

    @Test
    void concurrentForgotPasswordSpamSendsOnlyOneEmail() throws Exception {
        ConcurrentHashMap<String, String> store = new ConcurrentHashMap<>();
        StringRedisTemplate redis = mockAtomicRedis(store);
        OtpIssueGuard guard = new OtpIssueGuard(redis);
        IAuthEmailService emailService = mock(IAuthEmailService.class);
        UserRepository userRepo = mock(UserRepository.class);
        User customer = User.builder().id("cust-1").email("cust@holiday.com").build();
        when(userRepo.findByEmailAndDeletedAtIsNull("cust@holiday.com")).thenReturn(Optional.of(customer));

        AuthenticationServiceImpl authService = new AuthenticationServiceImpl(
                userRepo,
                mock(RoleRepository.class),
                mock(PasswordEncoder.class),
                mock(AuthenticationManager.class),
                mock(ITokenManagementService.class),
                mock(ITwoFactorAuthService.class),
                emailService,
                guard,
                redis,
                new ObjectMapper()
        );

        ForgotPasswordRequest req = new ForgotPasswordRequest();
        req.setEmail("cust@holiday.com");

        int threads = 8;
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch doneGate = new CountDownLatch(threads);
        AtomicInteger successes = new AtomicInteger();

        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                pool.submit(() -> {
                    try {
                        startGate.await();
                        authService.forgotPassword(req, "127.0.0.1");
                        successes.incrementAndGet();
                    } catch (IllegalArgumentException ignored) {
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    } finally {
                        doneGate.countDown();
                    }
                });
            }
            startGate.countDown();
            assertTrue(doneGate.await(5, TimeUnit.SECONDS));
        }

        assertEquals(1, successes.get());
        verify(emailService, times(1)).sendResetPasswordEmail(eq("cust@holiday.com"), anyString(), any(Runnable.class));
    }
}

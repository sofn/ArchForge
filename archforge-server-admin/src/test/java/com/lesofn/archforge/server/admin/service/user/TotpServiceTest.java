package com.lesofn.archforge.server.admin.service.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthErrorCode;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException;
import com.lesofn.archforge.infrastructure.auth.service.SessionTokenCoordinator;
import com.lesofn.archforge.infrastructure.auth.service.LoginAttemptService;
import com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.server.admin.dto.TotpRecoveryCodesResponse;
import com.lesofn.archforge.server.admin.dto.TotpSetupResponse;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.apache.commons.codec.binary.Base32;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.crypto.password.PasswordEncoder;

@Tag("P0")
class TotpServiceTest {
    private final SysUserService users = mock(SysUserService.class);
    private final TotpSecretStore store = mock(TotpSecretStore.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final SessionTokenCoordinator coordinator = mock(SessionTokenCoordinator.class);
    private final UserSessionRevoker revoker = mock(UserSessionRevoker.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final Clock clock = mock(Clock.class);
    private final LoginAttemptService loginAttempts = mock(LoginAttemptService.class);
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.ofEpochSecond(59));
    private final Map<String, String> cache = new HashMap<>();
    private final SysUser user = new SysUser().setUserId(7L).setUsername("fixture").setStatus(1).setPassword("encoded");
    private final String secret = new Base32().encodeAsString("12345678901234567890".getBytes(StandardCharsets.US_ASCII));
    private TotpService service;

    @BeforeEach
    void setUp() {
        ArchForgeProperties properties = new ArchForgeProperties();
        properties.getTotp().setEnabled(true);
        service = new TotpService(users, store, redis, coordinator, revoker, encoder, properties, mock(
                Environment.class), clock, loginAttempts);
        when(clock.instant()).thenAnswer(call -> now.get());
        when(users.findById(7L)).thenReturn(Optional.of(user));
        when(store.find(7L)).thenReturn(Optional.of(new TotpSecretStore.State("encrypted", "v1", -1)));
        when(store.decrypt(7L, "encrypted")).thenReturn(secret);
        when(store.claimStep(eq(7L), anyString(), anyLong())).thenReturn(true);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenAnswer(call -> cache.get(call.getArgument(0)));
        doAnswer(call -> {
            cache.put(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(values).set(anyString(), anyString(), any(Duration.class));
        when(redis.delete(anyString())).thenAnswer(call -> cache.remove(call.getArgument(0)) != null);
        when(coordinator.withUserLock(anyLong(), any())).thenAnswer(call -> {
            Supplier<?> action = call.getArgument(1);
            return action.get();
        });
        when(encoder.matches("password", "encoded")).thenReturn(true);
    }

    @Test
    void acceptsRfc6238SixDigitVectorAndOnlyOneAdjacentStepEachSide() {
        assertEquals(1, service.matchingStep(secret, "287082", -1));
        assertEquals(0, service.matchingStep(secret, "755224", -1));
        assertEquals(2, service.matchingStep(secret, "359152", -1));
        assertEquals(-1, service.matchingStep(secret, "969429", -1));
        assertEquals(-1, service.matchingStep(secret, "287082", 1));
        assertEquals(-1, service.matchingStep(secret, "28708", -1));
    }

    @Test
    void noCompletionBeforeValidFactorAndChallengeIsConsumedExactlyOnce() {
        String id = service.createChallenge(7L);
        AtomicInteger completions = new AtomicInteger();
        assertThrows(AdminAuthException.class, () -> service.verifyChallenge(id, "000000", null,
                uid -> completions.incrementAndGet()));
        assertEquals(0, completions.get());
        Integer completed = service.verifyChallenge(id, "287082", null, uid -> completions.incrementAndGet());
        assertEquals(Integer.valueOf(1), completed);
        assertThrows(AdminAuthException.class, () -> service.verifyChallenge(id, "287082", null,
                uid -> completions.incrementAndGet()));
        assertEquals(1, completions.get());
        verify(store).claimStep(7L, "v1", 1);
    }

    @Test
    void fiveFailuresExpireChallengeImmediatelyAndTtlDoesNotExtend() {
        String id = service.createChallenge(7L);
        for (int attempt = 0; attempt < 5; attempt++) {
            assertThrows(AdminAuthException.class, () -> service.verifyChallenge(id, "000000", null, uid -> "issued"));
        }
        assertFalse(cache.containsKey(TotpService.CHALLENGE_PREFIX + id));
        AdminAuthException exhausted = assertThrows(AdminAuthException.class,
                () -> service.verifyChallenge(id, "287082", null, uid -> "issued"));
        assertEquals(AdminAuthErrorCode.TOTP_CHALLENGE_INVALID.getCode(), exhausted.getErrorInfo().getCode());
        String expired = service.createChallenge(7L);
        now.set(java.util.Objects.requireNonNull(now.get()).plusSeconds(300));
        assertThrows(AdminAuthException.class, () -> service.verifyChallenge(expired, "287082", null, uid -> "issued"));
        assertFalse(cache.containsKey(TotpService.CHALLENGE_PREFIX + expired));
    }

    @Test
    void failuresAcrossFreshChallengesCountAgainstTheSameAccount() {
        for (int attempt = 0; attempt < 3; attempt++) {
            String challenge = service.createChallenge(7L);
            assertThrows(AdminAuthException.class,
                    () -> service.verifyChallenge(challenge, "000000", null, uid -> "issued"));
        }
        verify(loginAttempts, times(3)).recordFailure("fixture");
        verify(loginAttempts, never()).clearAttempts(anyString());
    }

    @Test
    void lockedAccountCannotVerifyAnOutstandingChallengeOrCreateAnother() {
        String challenge = service.createChallenge(7L);
        doThrow(new AdminAuthException(AdminAuthErrorCode.E_LOGIN_ACCOUNT_LOCKED, 1))
                .when(loginAttempts).checkNotLocked("fixture");
        AdminAuthException refused = assertThrows(AdminAuthException.class,
                () -> service.verifyChallenge(challenge, "287082", null, uid -> "issued"));
        assertEquals(AdminAuthErrorCode.E_LOGIN_ACCOUNT_LOCKED.getCode(), refused.getErrorInfo().getCode());
        assertThrows(AdminAuthException.class, () -> service.createChallenge(7L));
        verify(store, never()).claimStep(anyLong(), anyString(), anyLong());
    }

    @Test
    void passwordOrSecurityVersionChangeInvalidatesAnOutstandingChallenge() {
        String id = service.createChallenge(7L);
        user.setPassword("reset-credential");
        assertThrows(AdminAuthException.class, () -> service.verifyChallenge(id, "287082", null, uid -> "issued"));
        assertFalse(cache.containsKey(TotpService.CHALLENGE_PREFIX + id));
        String second = service.createChallenge(7L);
        when(store.find(7L)).thenReturn(Optional.of(new TotpSecretStore.State("encrypted", "v2", -1)));
        assertThrows(AdminAuthException.class, () -> service.verifyChallenge(second, "287082", null, uid -> "issued"));
        assertFalse(cache.containsKey(TotpService.CHALLENGE_PREFIX + second));
    }

    @Test
    void atomicStepOrRecoveryConsumptionRejectsReplay() {
        when(store.claimStep(7L, "v1", 1)).thenReturn(false);
        assertThrows(AdminAuthException.class,
                () -> service.verifyChallenge(service.createChallenge(7L), "287082", null, uid -> "issued"));
        String recovery = "A".repeat(24);
        AtomicBoolean spent = new AtomicBoolean();
        when(store.consumeRecoveryCode(7L, TotpService.hash(recovery))).thenAnswer(call -> !spent.getAndSet(true));
        assertEquals("issued", service.verifyChallenge(service.createChallenge(7L), null, recovery, uid -> "issued"));
        assertThrows(AdminAuthException.class,
                () -> service.verifyChallenge(service.createChallenge(7L), null, recovery, uid -> "issued"));
    }

    @Test
    void enrollmentNeedsRecentPasswordAndRotationReturnsTenCodesWithOnlyHashesStored() {
        when(store.find(7L)).thenReturn(Optional.empty());
        assertThrows(AdminAuthException.class, () -> service.setup(7L, "wrong"));
        when(store.encrypt(eq(7L), anyString())).thenReturn("encrypted");
        TotpSetupResponse setup = service.setup(7L, "password");
        assertEquals(300, setup.expiresIn());
        assertTrue(setup.otpauthUri().contains("digits=6&period=30"));
        now.set(java.util.Objects.requireNonNull(now.get()).plusSeconds(300));
        assertThrows(AdminAuthException.class, () -> service.confirm(7L, setup.enrollmentId(), "287082"));
        when(store.find(7L)).thenReturn(Optional.of(new TotpSecretStore.State("encrypted", "v1", -1)));
        String recovery = "A".repeat(24);
        when(store.consumeRecoveryCode(7L, TotpService.hash(recovery))).thenReturn(true);
        AtomicReference<List<String>> hashes = new AtomicReference<>();
        doAnswer(call -> {
            hashes.set(call.getArgument(2));
            return null;
        }).when(store).rotate(eq(7L), anyString(), any());
        TotpRecoveryCodesResponse response = service.rotateRecoveryCodes(7L, "password", null, recovery);
        assertEquals(10, response.recoveryCodes().size());
        assertEquals(10, response.recoveryCodes().stream().distinct().count());
        assertEquals(response.recoveryCodes().stream().map(TotpService::hash).toList(), hashes.get());
        assertFalse(response.recoveryCodes().stream().anyMatch(java.util.Objects.requireNonNull(hashes.get())::contains));
        verify(revoker).revokeAll(7L);
    }
}

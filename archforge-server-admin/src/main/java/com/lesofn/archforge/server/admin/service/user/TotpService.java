package com.lesofn.archforge.server.admin.service.user;

import com.eatthepath.otp.TimeBasedOneTimePasswordGenerator;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthErrorCode;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException;
import com.lesofn.archforge.infrastructure.auth.service.SessionTokenCoordinator;
import com.lesofn.archforge.infrastructure.auth.service.LoginAttemptService;
import com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import com.lesofn.archforge.server.admin.dto.TotpSetupResponse;
import com.lesofn.archforge.server.admin.dto.TotpStatusResponse;
import com.lesofn.archforge.server.admin.dto.TotpRecoveryCodesResponse;
import com.lesofn.archforge.server.admin.service.login.AdminPasswordTransport;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import javax.crypto.spec.SecretKeySpec;
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.binary.Base32;
import org.jspecify.annotations.Nullable;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Password, challenge, replay and recovery state mutate under the shared distributed user lock. */
@Service
@RequiredArgsConstructor
public class TotpService {
    static final String CHALLENGE_PREFIX = "admin-totp-challenge:";
    static final String ENROLLMENT_PREFIX = "admin-totp-enrollment:";
    private static final int LIFETIME_SECONDS = 300;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final TimeBasedOneTimePasswordGenerator GENERATOR = new TimeBasedOneTimePasswordGenerator(Duration.ofSeconds(
            30), 6, TimeBasedOneTimePasswordGenerator.TOTP_ALGORITHM_HMAC_SHA1);
    private final SysUserService users;
    private final TotpSecretStore store;
    private final StringRedisTemplate redis;
    private final SessionTokenCoordinator coordinator;
    private final UserSessionRevoker revoker;
    private final PasswordEncoder passwordEncoder;
    private final ArchForgeProperties properties;
    private final Environment environment;
    private final Clock clock;
    private final LoginAttemptService loginAttemptService;

    public TotpStatusResponse status(Long userId) {
        boolean available = properties.getTotp().isEnabled();
        boolean enabled = available && store.find(userId).isPresent();
        return new TotpStatusResponse(available, enabled, enabled ? store.recoveryCount(userId) : 0);
    }

    public boolean requiresChallenge(Long userId) {
        return properties.getTotp().isEnabled() && store.find(userId).isPresent();
    }

    /** A refresh token is bound to both the credential and MFA security state at issuance. */
    public String securityStamp(Long userId) {
        SysUser user = currentUser(userId);
        String version = properties.getTotp().isEnabled() ? store.find(userId).map(TotpSecretStore.State::securityVersion)
                .orElse("") : "";
        return fingerprint(user) + ":" + version;
    }

    public String createChallenge(Long userId) {
        requireEnabled();
        return coordinator.withUserLock(userId, () -> {
            SysUser user = currentUser(userId);
            loginAttemptService.checkNotLocked(user.getUsername());
            TotpSecretStore.State state = state(userId);
            String id = id();
            Challenge challenge = new Challenge(userId, fingerprint(user), state.securityVersion(), 0, clock.instant()
                    .getEpochSecond() + LIFETIME_SECONDS);
            putChallenge(id, challenge);
            return id;
        });
    }

    public <T> T verifyChallenge(String id, @Nullable String code, @Nullable String recoveryCode, Function<Long, T> complete) {
        requireEnabled();
        Challenge initial = challenge(id);
        return coordinator.withUserLock(initial.userId(), () -> {
            Challenge challenge = challenge(id);
            SysUser user = currentUser(challenge.userId());
            loginAttemptService.checkNotLocked(user.getUsername());
            TotpSecretStore.State state = state(challenge.userId());
            if (!fingerprint(user).equals(challenge.fingerprint()) || !state.securityVersion().equals(challenge.version())) {
                redis.delete(CHALLENGE_PREFIX + id);
                throw error(AdminAuthErrorCode.TOTP_CHALLENGE_INVALID);
            }
            try {
                verifyFactor(challenge.userId(), state, code, recoveryCode);
            } catch (AdminAuthException invalid) {
                loginAttemptService.recordFailure(user.getUsername());
                int attempts = challenge.attempts() + 1;
                if (attempts >= 5) {
                    redis.delete(CHALLENGE_PREFIX + id);
                } else {
                    putChallenge(id, new Challenge(challenge.userId(), challenge.fingerprint(), challenge
                            .version(), attempts, challenge.expiresAt()));
                }
                throw invalid;
            }
            redis.delete(CHALLENGE_PREFIX + id);
            return complete.apply(challenge.userId());
        });
    }

    public TotpSetupResponse setup(Long userId, String password) {
        requireEnabled();
        return coordinator.withUserLock(userId, () -> {
            SysUser user = currentUser(userId);
            reauthenticate(user, password);
            if (store.find(userId).isPresent()) {
                throw error(AdminAuthErrorCode.TOTP_INVALID);
            }
            byte[] bytes = new byte[20];
            RANDOM.nextBytes(bytes);
            String secret = new Base32().encodeAsString(bytes);
            String id = id();
            String pending = userId + "|" + fingerprint(user) + "|" + store.encrypt(userId, secret) + "|" +
                    (clock.instant().getEpochSecond() + LIFETIME_SECONDS);
            redis.opsForValue().set(ENROLLMENT_PREFIX + id, pending, Duration.ofSeconds(LIFETIME_SECONDS));
            String issuer = properties.getTotp().getIssuer();
            String uri = "otpauth://totp/" + encode(issuer + ":" + user.getUsername()) + "?secret=" + secret +
                    "&issuer=" + encode(issuer) + "&algorithm=SHA1&digits=6&period=30";
            return new TotpSetupResponse(id, secret, uri, LIFETIME_SECONDS);
        });
    }

    public TotpRecoveryCodesResponse confirm(Long userId, String enrollmentId, String code) {
        requireEnabled();
        return coordinator.withUserLock(userId, () -> {
            String pending = redis.opsForValue().get(ENROLLMENT_PREFIX + enrollmentId);
            if (pending == null) {
                throw error(AdminAuthErrorCode.TOTP_CHALLENGE_INVALID);
            }
            String[] parts = pending.split("\\|", -1);
            SysUser user = currentUser(userId);
            if (parts.length != 4 || !String.valueOf(userId).equals(parts[0]) || !fingerprint(user).equals(parts[1]) ||
                    clock.instant().getEpochSecond() >= Long.parseLong(parts[3]) || store.find(userId).isPresent()) {
                redis.delete(ENROLLMENT_PREFIX + enrollmentId);
                throw error(AdminAuthErrorCode.TOTP_CHALLENGE_INVALID);
            }
            String secret = store.decrypt(userId, parts[2]);
            long step = matchingStep(secret, code, -1);
            if (step < 0) {
                throw error(AdminAuthErrorCode.TOTP_INVALID);
            }
            List<String> codes = recoveryCodes();
            store.enable(userId, new TotpSecretStore.State(parts[2], id(), step), codes.stream().map(TotpService::hash)
                    .toList());
            redis.delete(ENROLLMENT_PREFIX + enrollmentId);
            revoker.revokeAll(userId);
            return new TotpRecoveryCodesResponse(codes);
        });
    }

    public void disable(Long userId, String password, @Nullable String code, @Nullable String recoveryCode) {
        requireEnabled();
        coordinator.withUserLock(userId, () -> {
            reauthenticate(currentUser(userId), password);
            verifyFactor(userId, state(userId), code, recoveryCode);
            store.disable(userId);
            revoker.revokeAll(userId);
            return true;
        });
    }

    /** Administrator recovery uses the user-management permission and target scope before entering this method. */
    public void resetForAdmin(Long userId) {
        coordinator.withUserLock(userId, () -> {
            store.disable(userId);
            revoker.revokeAll(userId);
            return true;
        });
    }

    public TotpRecoveryCodesResponse rotateRecoveryCodes(Long userId, String password, @Nullable String code,
            @Nullable String recoveryCode) {
        requireEnabled();
        return coordinator.withUserLock(userId, () -> {
            reauthenticate(currentUser(userId), password);
            verifyFactor(userId, state(userId), code, recoveryCode);
            List<String> codes = recoveryCodes();
            store.rotate(userId, id(), codes.stream().map(TotpService::hash).toList());
            revoker.revokeAll(userId);
            return new TotpRecoveryCodesResponse(codes);
        });
    }

    private void verifyFactor(Long userId, TotpSecretStore.State state, @Nullable String code, @Nullable String recoveryCode) {
        if ((code == null) == (recoveryCode == null)) {
            throw error(AdminAuthErrorCode.TOTP_INVALID);
        }
        if (recoveryCode != null) {
            if (!recoveryCode.matches("[A-Za-z0-9_-]{24}") || !store.consumeRecoveryCode(userId, hash(recoveryCode))) {
                throw error(AdminAuthErrorCode.TOTP_INVALID);
            }
            return;
        }
        long step = matchingStep(store.decrypt(userId, state.encryptedSecret()), code, state.lastAcceptedStep());
        if (step < 0 || !store.claimStep(userId, state.securityVersion(), step)) {
            throw error(AdminAuthErrorCode.TOTP_INVALID);
        }
    }

    long matchingStep(String secret, @Nullable String code, long lastAcceptedStep) {
        if (code == null || !code.matches("[0-9]{6}")) {
            return -1;
        }
        Instant now = clock.instant();
        for (int offset : new int[] {
                0, -1, 1
        }) {
            Instant time = now.plusSeconds(offset * 30L);
            long step = time.getEpochSecond() / 30;
            if (step > lastAcceptedStep) {
                try {
                    String expected = GENERATOR.generateOneTimePasswordString(
                            new SecretKeySpec(new Base32().decode(secret), GENERATOR.getAlgorithm()), time, Locale.ROOT);
                    if (MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), code.getBytes(
                            StandardCharsets.UTF_8))) {
                        return step;
                    }
                } catch (InvalidKeyException invalid) {
                    throw new IllegalStateException("Cannot verify TOTP secret", invalid);
                }
            }
        }
        return -1;
    }

    private Challenge challenge(String id) {
        if (!id.matches("[a-f0-9]{32}")) {
            throw error(AdminAuthErrorCode.TOTP_CHALLENGE_INVALID);
        }
        String payload = redis.opsForValue().get(CHALLENGE_PREFIX + id);
        if (payload == null) {
            throw error(AdminAuthErrorCode.TOTP_CHALLENGE_INVALID);
        }
        String[] parts = payload.split("\\|", -1);
        if (parts.length != 5) {
            throw error(AdminAuthErrorCode.TOTP_CHALLENGE_INVALID);
        }
        Challenge challenge = new Challenge(Long.valueOf(parts[0]), parts[1], parts[2], Integer.parseInt(parts[3]), Long
                .parseLong(parts[4]));
        if (challenge.attempts() >= 5 || clock.instant().getEpochSecond() >= challenge.expiresAt()) {
            redis.delete(CHALLENGE_PREFIX + id);
            throw error(AdminAuthErrorCode.TOTP_CHALLENGE_INVALID);
        }
        return challenge;
    }

    private void putChallenge(String id, Challenge challenge) {
        long seconds = challenge.expiresAt() - clock.instant().getEpochSecond();
        if (seconds <= 0) {
            redis.delete(CHALLENGE_PREFIX + id);
            throw error(AdminAuthErrorCode.TOTP_CHALLENGE_INVALID);
        }
        redis.opsForValue().set(CHALLENGE_PREFIX + id, challenge.userId() + "|" + challenge.fingerprint() + "|" +
                challenge.version() + "|" + challenge.attempts() + "|" + challenge.expiresAt(), Duration.ofSeconds(seconds));
    }

    private record Challenge(Long userId, String fingerprint, String version, int attempts, long expiresAt) {
    }

    private SysUser currentUser(Long userId) {
        SysUser user = users.findById(userId).orElseThrow(() -> error(AdminAuthErrorCode.TOTP_CHALLENGE_INVALID));
        if (!user.canLogin()) {
            throw error(AdminAuthErrorCode.TOTP_CHALLENGE_INVALID);
        }
        return user;
    }

    private TotpSecretStore.State state(Long userId) {
        return store.find(userId).orElseThrow(() -> error(AdminAuthErrorCode.TOTP_CHALLENGE_INVALID));
    }

    private void reauthenticate(SysUser user, String password) {
        String plaintext = AdminPasswordTransport.decrypt(password, properties, environment);
        if (!passwordEncoder.matches(plaintext, user.getPassword())) {
            throw error(AdminAuthErrorCode.TOTP_REAUTHENTICATION_REQUIRED);
        }
    }

    private void requireEnabled() {
        if (!properties.getTotp().isEnabled()) {
            throw error(AdminAuthErrorCode.TOTP_UNAVAILABLE);
        }
    }

    private static String fingerprint(SysUser user) {
        @Nullable
        String password = user.getPassword();
        return hash(password == null ? "" : password);
    }

    static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(
                    StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 is unavailable", unavailable);
        }
    }

    private static List<String> recoveryCodes() {
        Set<String> codes = new LinkedHashSet<>();
        while (codes.size() < 10) {
            byte[] bytes = new byte[18];
            RANDOM.nextBytes(bytes);
            codes.add(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
        }
        return List.copyOf(codes);
    }

    private static String id() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static AdminAuthException error(AdminAuthErrorCode code) {
        return new AdminAuthException(code);
    }
}

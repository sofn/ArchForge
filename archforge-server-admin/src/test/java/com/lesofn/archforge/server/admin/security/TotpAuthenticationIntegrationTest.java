package com.lesofn.archforge.server.admin.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.eatthepath.otp.TimeBasedOneTimePasswordGenerator;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException;
import com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.user.api.domain.SysUser;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import javax.crypto.spec.SecretKeySpec;
import org.apache.commons.codec.binary.Base32;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class TotpAuthenticationIntegrationTest extends AbstractAccountSecurityIntegrationTest {
    @Test
    void enrollmentChallengesReplayRecoveryRotationAndDisableUseRealHttpAndStorage() throws Exception {
        SysUser user = account(false);
        JsonNode passwordLogin = login(user, OLD_PASSWORD).path("data");
        String oldAccess = passwordLogin.path("accessToken").asString();
        String oldRefresh = passwordLogin.path("refreshToken").asString();
        assertEquals(10139, post("/admin/user/totp/setup", oldAccess, Map.of("password", "wrong")).path("code").asInt());
        JsonNode setup = post("/admin/user/totp/setup", oldAccess, Map.of("password", OLD_PASSWORD)).path("data");
        String secret = setup.path("secret").asString();
        JsonNode confirmed = post("/admin/user/totp/confirm", oldAccess,
                Map.of("enrollmentId", setup.path("enrollmentId").asString(), "code", code(secret, Instant.now())));
        assertEquals(0, confirmed.path("code").asInt(), confirmed.toString());
        JsonNode codes = confirmed.path("data").path("recoveryCodes");
        assertEquals(10, codes.size());
        String encrypted = jdbc.queryForObject("SELECT encrypted_secret FROM sys_user_totp WHERE user_id = ?", String.class,
                user.getUserId());
        assertFalse(java.util.Objects.requireNonNull(encrypted).contains(secret));
        assertNull(StpAdminUtil.STP_LOGIC.getLoginIdByToken(oldAccess));
        assertNull(redis.opsForValue().get(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + oldRefresh));
        assertNull(redis.opsForValue().get(UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX + oldRefresh));
        JsonNode challenge = login(user, OLD_PASSWORD).path("data");
        assertTrue(challenge.path("totpRequired").asBoolean());
        assertTrue(challenge.path("accessToken").isNull() || challenge.path("accessToken").isMissingNode());
        assertTrue(challenge.path("refreshToken").isNull() || challenge.path("refreshToken").isMissingNode());
        String challengeId = challenge.path("challengeId").asString();
        JsonNode verified = post("/admin/auth/totp/verify", null,
                Map.of("challengeId", challengeId, "recoveryCode", codes.get(0).asString()));
        assertEquals(0, verified.path("code").asInt(), verified.toString());
        String access = verified.path("data").path("accessToken").asString();
        assertEquals(0, get("/admin/user/totp", access).path("code").asInt());
        assertEquals(10138, post("/admin/auth/totp/verify", null,
                Map.of("challengeId", challengeId, "recoveryCode", codes.get(1).asString())).path("code").asInt());
        JsonNode second = login(user, OLD_PASSWORD).path("data");
        assertEquals(10137, post("/admin/auth/totp/verify", null,
                Map.of("challengeId", second.path("challengeId").asString(), "recoveryCode", codes.get(0).asString()))
                .path("code").asInt());
        Long accepted = jdbc.queryForObject("SELECT last_accepted_step FROM sys_user_totp WHERE user_id = ?", Long.class,
                user.getUserId());
        String nextCode = code(secret, Instant.ofEpochSecond((java.util.Objects.requireNonNull(accepted) + 1) * 30));
        JsonNode otpLogin = post("/admin/auth/totp/verify", null,
                Map.of("challengeId", second.path("challengeId").asString(), "code", nextCode));
        assertEquals(0, otpLogin.path("code").asInt(), otpLogin.toString());
        JsonNode replay = login(user, OLD_PASSWORD).path("data");
        assertEquals(10137, post("/admin/auth/totp/verify", null,
                Map.of("challengeId", replay.path("challengeId").asString(), "code", nextCode)).path("code").asInt());
        JsonNode rotated = post("/admin/user/totp/recovery-codes", access,
                Map.of("password", OLD_PASSWORD, "recoveryCode", codes.get(1).asString()));
        assertEquals(0, rotated.path("code").asInt(), rotated.toString());
        assertNull(StpAdminUtil.STP_LOGIC.getLoginIdByToken(access));
        assertEquals(10138, post("/admin/auth/totp/verify", null,
                Map.of("challengeId", replay.path("challengeId").asString(), "recoveryCode", codes.get(2).asString()))
                .path("code").asInt());
        JsonNode rotatedCodes = rotated.path("data").path("recoveryCodes");
        JsonNode finalChallenge = login(user, OLD_PASSWORD).path("data");
        JsonNode finalLogin = post("/admin/auth/totp/verify", null,
                Map.of("challengeId", finalChallenge.path("challengeId").asString(), "recoveryCode", rotatedCodes.get(0)
                        .asString()));
        String finalAccess = finalLogin.path("data").path("accessToken").asString();
        assertEquals(10139, post("/admin/user/totp/disable", finalAccess,
                Map.of("password", "wrong", "recoveryCode", rotatedCodes.get(1).asString())).path("code").asInt());
        assertTrue(totp.status(user.getUserId()).enabled());
        assertEquals(0, post("/admin/user/totp/disable", finalAccess,
                Map.of("password", OLD_PASSWORD, "recoveryCode", rotatedCodes.get(1).asString())).path("code").asInt());
        assertFalse(totp.status(user.getUserId()).enabled());
        assertNull(StpAdminUtil.STP_LOGIC.getLoginIdByToken(finalAccess));
        assertFalse(login(user, OLD_PASSWORD).path("data").path("totpRequired").asBoolean());
    }

    @Test
    void challengeExpiresAndFiveFailuresPreventAnyCompletionAfterARealEnrollment() throws Exception {
        SysUser user = account(false);
        String access = login(user, OLD_PASSWORD).path("data").path("accessToken").asString();
        JsonNode setup = post("/admin/user/totp/setup", access, Map.of("password", OLD_PASSWORD)).path("data");
        assertEquals(0, post("/admin/user/totp/confirm", access,
                Map.of("enrollmentId", setup.path("enrollmentId").asString(), "code", code(setup.path("secret").asString(),
                        Instant.now()))).path("code").asInt());
        String expired = totp.createChallenge(user.getUserId());
        redis.expire("admin-totp-challenge:" + expired, Duration.ZERO);
        org.junit.jupiter.api.Assertions.assertThrows(AdminAuthException.class,
                () -> totp.verifyChallenge(expired, "000000", null, uid -> "issued"));
        String exhausted = totp.createChallenge(user.getUserId());
        for (int attempt = 0; attempt < 5; attempt++) {
            org.junit.jupiter.api.Assertions.assertThrows(AdminAuthException.class,
                    () -> totp.verifyChallenge(exhausted, null, "A".repeat(24), uid -> "issued"));
        }
        assertFalse(Boolean.TRUE.equals(redis.hasKey("admin-totp-challenge:" + exhausted)));
        String stale = totp.createChallenge(user.getUserId());
        users.updatePassword(user.getUserId(), encoder.encode(NEW_PASSWORD));
        org.junit.jupiter.api.Assertions.assertThrows(AdminAuthException.class,
                () -> totp.verifyChallenge(stale, "000000", null, uid -> "issued"));
        assertFalse(Boolean.TRUE.equals(redis.hasKey("admin-totp-challenge:" + stale)));
    }

    private static String code(String secret, Instant time) throws Exception {
        TimeBasedOneTimePasswordGenerator generator = new TimeBasedOneTimePasswordGenerator(Duration.ofSeconds(30), 6);
        return generator.generateOneTimePasswordString(new SecretKeySpec(new Base32().decode(secret), generator.getAlgorithm()),
                time, Locale.ROOT);
    }
}

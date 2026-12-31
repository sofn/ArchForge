package com.lesofn.archforge.server.admin.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.eatthepath.otp.TimeBasedOneTimePasswordGenerator;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthErrorCode;
import com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.infrastructure.auth.stp.StpWebUtil;
import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import com.lesofn.archforge.user.api.domain.SysUser;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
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
        enroll(user);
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
        AdminAuthException locked = org.junit.jupiter.api.Assertions.assertThrows(AdminAuthException.class,
                () -> totp.createChallenge(user.getUserId()));
        assertEquals(AdminAuthErrorCode.E_LOGIN_ACCOUNT_LOCKED.getCode(), locked.getErrorInfo().getCode());
    }

    @Test
    void credentialChangeInvalidatesAnOutstandingChallengeAfterRealEnrollment() throws Exception {
        SysUser user = account(false);
        enroll(user);
        String stale = totp.createChallenge(user.getUserId());
        users.updatePassword(user.getUserId(), encoder.encode(NEW_PASSWORD));
        org.junit.jupiter.api.Assertions.assertThrows(AdminAuthException.class,
                () -> totp.verifyChallenge(stale, "000000", null, uid -> "issued"));
        assertFalse(Boolean.TRUE.equals(redis.hasKey("admin-totp-challenge:" + stale)));
    }

    @Test
    void failuresAcrossFreshChallengesAndDifferentIpsLockTheAccount() throws Exception {
        SysUser user = account(false);
        JsonNode recovery = enroll(user).path("recoveryCodes");
        String outstanding = totp.createChallenge(user.getUserId());
        for (int attempt = 1; attempt <= 5; attempt++) {
            JsonNode challenge = login(user, OLD_PASSWORD);
            assertEquals(0, challenge.path("code").asInt(), challenge.toString());
            assertTrue(challenge.path("data").path("totpRequired").asBoolean());
            JsonNode invalid = post("/admin/auth/totp/verify", null,
                    Map.of("challengeId", challenge.path("data").path("challengeId").asString(),
                            "recoveryCode", "A".repeat(24)));
            assertEquals(10137, invalid.path("code").asInt(), invalid.toString());
            assertEquals(String.valueOf(attempt), redis.opsForValue().get("login:attempts:" + user.getUsername()));
        }
        assertEquals(10133, login(user, OLD_PASSWORD).path("code").asInt());
        assertEquals(10133, post("/admin/auth/totp/verify", null,
                Map.of("challengeId", outstanding, "recoveryCode", recovery.get(0).asString())).path("code").asInt());
        assertEquals("5", redis.opsForValue().get("login:attempts:" + user.getUsername()));
    }

    @Test
    void completeSecondFactorSuccessClearsEarlierFailures() throws Exception {
        SysUser user = account(false);
        JsonNode recovery = enroll(user).path("recoveryCodes");
        String first = login(user, OLD_PASSWORD).path("data").path("challengeId").asString();
        assertEquals(10137, post("/admin/auth/totp/verify", null,
                Map.of("challengeId", first, "recoveryCode", "A".repeat(24))).path("code").asInt());
        String next = login(user, OLD_PASSWORD).path("data").path("challengeId").asString();
        assertEquals("1", redis.opsForValue().get("login:attempts:" + user.getUsername()));
        JsonNode completed = post("/admin/auth/totp/verify", null,
                Map.of("challengeId", next, "recoveryCode", recovery.get(0).asString()));
        assertEquals(0, completed.path("code").asInt(), completed.toString());
        assertFalse(completed.path("data").path("accessToken").asString().isBlank());
        assertNull(redis.opsForValue().get("login:attempts:" + user.getUsername()));
    }

    private JsonNode enroll(SysUser user) throws Exception {
        String access = login(user, OLD_PASSWORD).path("data").path("accessToken").asString();
        JsonNode setup = post("/admin/user/totp/setup", access, Map.of("password", OLD_PASSWORD)).path("data");
        JsonNode confirmed = post("/admin/user/totp/confirm", access,
                Map.of("enrollmentId", setup.path("enrollmentId").asString(),
                        "code", code(setup.path("secret").asString(), Instant.now())));
        assertEquals(0, confirmed.path("code").asInt(), confirmed.toString());
        return confirmed.path("data");
    }

    @Test
    void administratorRecoveryClearsMfaAndBothRealmsSessionsWithoutChangingThePassword() throws Exception {
        SysUser administrator = account(false);
        String administratorAccess = login(administrator, OLD_PASSWORD).path("data").path("accessToken").asString();
        SysUser target = account(false);
        JsonNode recovery = enroll(target).path("recoveryCodes");
        String challenge = login(target, OLD_PASSWORD).path("data").path("challengeId").asString();
        JsonNode authenticated = post("/admin/auth/totp/verify", null,
                Map.of("challengeId", challenge, "recoveryCode", recovery.get(0).asString())).path("data");
        String access = authenticated.path("accessToken").asString();
        String refresh = authenticated.path("refreshToken").asString();
        String pending = login(target, OLD_PASSWORD).path("data").path("challengeId").asString();
        String webAccess;
        SaTokenContextMockUtil.setMockContext();
        try {
            StpWebUtil.login(target.getUserId());
            webAccess = StpWebUtil.getTokenValue();
        } finally {
            SaTokenContextMockUtil.clearContext();
        }
        String webRefresh = UUID.randomUUID().toString().replace("-", "");
        redis.opsForValue().set(UserSessionRevoker.WEB_REFRESH_TOKEN_KEY_PREFIX + webRefresh,
                String.valueOf(target.getUserId()), Duration.ofMinutes(5));
        redis.opsForSet().add(UserSessionRevoker.WEB_USER_REFRESH_TOKENS_KEY_PREFIX + target.getUserId(), webRefresh);
        String passwordHash = users.findById(target.getUserId()).orElseThrow().getPassword();
        assertFalse(StpAdminUtil.STP_LOGIC.getLoginIdByToken(access) == null);
        assertFalse(StpWebUtil.STP_LOGIC.getLoginIdByToken(webAccess) == null);
        JsonNode reset = post("/admin/user/" + target.getUserId() + "/reset-totp", administratorAccess, Map.of());
        assertEquals(0, reset.path("code").asInt(), reset.toString());
        assertFalse(totp.status(target.getUserId()).enabled());
        assertEquals(0, totp.status(target.getUserId()).recoveryCodeCount());
        assertEquals(passwordHash, users.findById(target.getUserId()).orElseThrow().getPassword());
        assertNull(StpAdminUtil.STP_LOGIC.getLoginIdByToken(access));
        assertNull(StpWebUtil.STP_LOGIC.getLoginIdByToken(webAccess));
        assertNull(redis.opsForValue().get(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + refresh));
        assertNull(redis.opsForValue().get(UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX + refresh));
        assertNull(redis.opsForValue().get(UserSessionRevoker.WEB_REFRESH_TOKEN_KEY_PREFIX + webRefresh));
        assertEquals(10138, post("/admin/auth/totp/verify", null,
                Map.of("challengeId", pending, "recoveryCode", recovery.get(1).asString())).path("code").asInt());
        JsonNode nextLogin = login(target, OLD_PASSWORD);
        assertEquals(0, nextLogin.path("code").asInt(), nextLogin.toString());
        assertFalse(nextLogin.path("data").path("totpRequired").asBoolean());
    }

    @Test
    void missingPermissionAndOutOfScopeTargetsCannotBeReset() throws Exception {
        SysUser scoped = delegatedUser("system:user:resetPwd", 5);
        SysUser target = account(false);
        target.setIsAdmin(false);
        target.assignRole(scoped.getRoleId());
        users.update(target);
        enroll(target);
        String scopedAccess = login(scoped, OLD_PASSWORD).path("data").path("accessToken").asString();
        String path = "/admin/user/" + target.getUserId() + "/reset-totp";
        assertEquals(403, post(path, scopedAccess, Map.of()).path("code").asInt());
        assertTrue(totp.status(target.getUserId()).enabled());
        SysUser viewer = delegatedUser("system:user:list", 1);
        String viewerAccess = login(viewer, OLD_PASSWORD).path("data").path("accessToken").asString();
        assertEquals(403, post(path, viewerAccess, Map.of()).path("code").asInt());
        assertTrue(totp.status(target.getUserId()).enabled());
        assertEquals(401, post(path, null, Map.of()).path("code").asInt());
    }

    private SysUser delegatedUser(String permission, int scope) {
        String name = "recovery." + UUID.randomUUID().toString().substring(0, 8);
        Long roleId = java.util.Objects.requireNonNull(jdbc.queryForObject(
                "INSERT INTO sys_role(role_name,role_key,role_sort,data_scope,status,deleted) VALUES (?,?,1,?,1,0) RETURNING role_id",
                Long.class, name, name, scope));
        jdbc.update(
                "INSERT INTO sys_role_menu(role_id,menu_id) SELECT ?,menu_id FROM sys_menu WHERE permission=? AND deleted=0",
                roleId, permission);
        SysUser user = account(false);
        user.setIsAdmin(false);
        user.assignRole(roleId);
        return users.update(user);
    }

    private static String code(String secret, Instant time) throws Exception {
        TimeBasedOneTimePasswordGenerator generator = new TimeBasedOneTimePasswordGenerator(Duration.ofSeconds(30), 6);
        return generator.generateOneTimePasswordString(new SecretKeySpec(new Base32().decode(secret), generator.getAlgorithm()),
                time, Locale.ROOT);
    }
}

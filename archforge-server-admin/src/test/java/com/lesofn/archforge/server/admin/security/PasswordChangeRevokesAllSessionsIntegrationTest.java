package com.lesofn.archforge.server.admin.security;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import com.lesofn.archforge.common.auth.SystemLoginUser;
import com.lesofn.archforge.common.persistence.testsupport.AbstractIntegrationTest;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException;
import com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.infrastructure.auth.stp.StpWebUtil;
import com.lesofn.archforge.server.admin.Application;
import com.lesofn.archforge.server.admin.dto.request.UserChangePasswordRequest;
import com.lesofn.archforge.server.admin.dto.request.UserPasswordRequest;
import com.lesofn.archforge.server.admin.service.login.TokenService;
import com.lesofn.archforge.server.admin.service.user.AdminUserService;
import com.lesofn.archforge.user.api.domain.SysUser;
import com.lesofn.archforge.user.api.service.SysUserService;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest(classes = Application.class, properties = "arch-forge.scheduler.enabled=false")
class PasswordChangeRevokesAllSessionsIntegrationTest extends AbstractIntegrationTest {
    @Autowired
    private SysUserService users;
    @Autowired
    private AdminUserService admin;
    @Autowired
    private TokenService tokens;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private PasswordEncoder encoder;

    @ParameterizedTest
    @ValueSource(booleans = {
            false, true
    })
    void passwordChangeAndAdministratorResetRevokeBothRealmsAndAllIndexedRefreshTokens(boolean administratorReset) {
        String username = "revoke." + UUID.randomUUID().toString().substring(0, 8);
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setNickname("Revocation fixture");
        user.prepareForCreate(encoder.encode("Old-Passw0rd"));
        users.create(user);
        SaTokenContextMockUtil.setMockContext();
        try {
            SystemLoginUser identity = new SystemLoginUser(user.getUserId(), false, username, null, null, null);
            String adminAccess = tokens.createTokenAndPutUserInCache(identity);
            String adminRefresh = tokens.createRefreshToken(identity);
            StpWebUtil.login(user.getUserId());
            String webAccess = StpWebUtil.getTokenValue();
            // Each realm uses the same HTTP header; bind the admin token for the self-service call.
            StpAdminUtil.STP_LOGIC.setTokenValue(adminAccess);
            assertTrue(StpAdminUtil.isLogin());
            String webRefresh = UUID.randomUUID().toString();
            redis.opsForValue().set(UserSessionRevoker.WEB_REFRESH_TOKEN_KEY_PREFIX + webRefresh,
                    String.valueOf(user.getUserId()), Duration.ofMinutes(1));
            redis.opsForSet().add(UserSessionRevoker.WEB_USER_REFRESH_TOKENS_KEY_PREFIX + user.getUserId(), webRefresh);
            UserChangePasswordRequest change = new UserChangePasswordRequest();
            change.setOldPassword("Wrong-Passw0rd");
            change.setNewPassword("New-Passw0rd");
            change.setConfirmPassword("New-Passw0rd");
            assertThrows(AdminAuthException.class, () -> admin.changeOwnPassword(change));
            assertNotNull(StpAdminUtil.STP_LOGIC.getLoginIdByToken(adminAccess));
            change.setOldPassword("Old-Passw0rd");
            if (administratorReset) {
                tokens.createTokenAndPutUserInCache(new SystemLoginUser(1L, true, "admin", null, null, null));
                UserPasswordRequest reset = new UserPasswordRequest();
                reset.setId(user.getUserId());
                reset.setNewPwd("New-Passw0rd");
                assertTrue(admin.resetPassword(reset));
            } else {
                assertTrue(admin.changeOwnPassword(change));
            }
            assertTrue(encoder.matches("New-Passw0rd", users.findById(user.getUserId()).orElseThrow().getPassword()));
            assertNull(StpAdminUtil.STP_LOGIC.getLoginIdByToken(adminAccess));
            assertNull(StpWebUtil.STP_LOGIC.getLoginIdByToken(webAccess));
            assertNull(redis.opsForValue().get(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + adminRefresh));
            assertNull(redis.opsForValue().get(UserSessionRevoker.WEB_REFRESH_TOKEN_KEY_PREFIX + webRefresh));
            assertThrows(AdminAuthException.class, () -> tokens.rotateRefreshToken(adminRefresh));
        } finally {
            SaTokenContextMockUtil.clearContext();
        }
    }
}

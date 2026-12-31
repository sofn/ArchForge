package com.lesofn.archforge.server.admin.service.login;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import com.lesofn.archforge.common.auth.SystemLoginUser;
import com.lesofn.archforge.infrastructure.auth.stp.LoginSessionKeys;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.common.auth.RoleInfo;
import com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import java.time.Duration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.SetOperations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TokenServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> values;
    @Mock
    private SetOperations<String, String> sets;
    @Mock
    private ArchForgeProperties properties;

    @Mock
    private AdminLoginUserFactory adminLoginUserFactory;

    @Mock
    private com.lesofn.archforge.server.admin.service.user.TotpService totpService;
    @Mock
    private com.lesofn.archforge.infrastructure.auth.service.SessionTokenCoordinator coordinator;

    @InjectMocks
    private TokenService tokenService;

    /** sa-token keeps its DAO in a static; whatever Spring context set it may since have been paused (Redis stopped). */
    private SaTokenDao previousDao;

    @BeforeEach
    void setUp() {
        previousDao = SaManager.getSaTokenDao();
        SaManager.setSaTokenDao(new SaTokenDaoDefaultImpl());
        SaTokenContextMockUtil.setMockContext();
        when(redisTemplate.opsForValue()).thenReturn(values);
        when(redisTemplate.opsForSet()).thenReturn(sets);
        when(properties.getToken()).thenReturn(new ArchForgeProperties.Token());
        when(totpService.securityStamp(1L)).thenReturn("current-state");
        when(coordinator.withUserLock(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenAnswer(
                call -> {
                    java.util.function.Supplier<?> action = call.getArgument(1);
                    return action.get();
                });
    }

    @AfterEach
    void tearDown() {
        StpAdminUtil.logout();
        SaTokenContextMockUtil.clearContext();
        SaManager.setSaTokenDao(previousDao);
    }

    @Test
    void createTokenPutsUserInSaTokenSession() {
        SystemLoginUser loginUser = new SystemLoginUser(1L, false, "admin", "pass", RoleInfo.EMPTY_ROLE, 1L);

        String token = tokenService.createTokenAndPutUserInCache(loginUser);

        assertNotNull(token);
        SystemLoginUser stored = (SystemLoginUser) StpAdminUtil.getSession().get(LoginSessionKeys.LOGIN_USER);
        assertEquals("admin", stored.getUsername());
        assertEquals(1L, stored.getUserId());
        assertNull(stored.getPassword());
    }

    @Test
    void createRefreshTokenStoresUserId() {
        SystemLoginUser loginUser = new SystemLoginUser(1L, false, "admin", "pass", RoleInfo.EMPTY_ROLE, 1L);

        String refreshToken = tokenService.createRefreshToken(loginUser);

        assertNotNull(refreshToken);
        assertEquals(32, refreshToken.length());
        verify(values).set(eq(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + refreshToken), eq("1"),
                eq(Duration.ofDays(30)));
        verify(sets).add(UserSessionRevoker.ADMIN_USER_REFRESH_TOKENS_KEY_PREFIX + "1", refreshToken);
    }

    @Test
    void getLoginUserByRefreshTokenReloadsUser() {
        SystemLoginUser user = new SystemLoginUser(1L, false, "admin", "pass", RoleInfo.EMPTY_ROLE, 1L);
        when(values.getAndDelete(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + "refresh")).thenReturn("1");
        when(values.getAndDelete(UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX + "refresh")).thenReturn("current-state");
        when(adminLoginUserFactory.loadByUserId(1L)).thenReturn(user);

        SystemLoginUser result = java.util.Objects.requireNonNull(tokenService.getLoginUserByRefreshToken("refresh"));

        assertEquals("admin", result.getUsername());
        assertEquals(1L, result.getUserId());
    }

    @Test
    void getLoginUserByRefreshTokenMissingReturnsNull() {
        when(values.getAndDelete(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + "refresh")).thenReturn(null);
        assertNull(tokenService.getLoginUserByRefreshToken("refresh"));
    }

    @Test
    void refreshRejectsMissingOrChangedSecurityStateAndRequiredPasswordChange() {
        when(values.get(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + "refresh")).thenReturn("1");
        when(values.getAndDelete(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + "refresh")).thenReturn("1");
        org.junit.jupiter.api.Assertions.assertThrows(com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException.class,
                () -> tokenService.rotateRefreshToken("refresh"));
        when(values.getAndDelete(UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX + "refresh")).thenReturn("old-state");
        when(values.get(UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX + "refresh")).thenReturn("old-state");
        org.junit.jupiter.api.Assertions.assertThrows(com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException.class,
                () -> tokenService.rotateRefreshToken("refresh"));
        when(values.getAndDelete(UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX + "refresh")).thenReturn("current-state");
        when(values.get(UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX + "refresh")).thenReturn("current-state");
        SystemLoginUser restricted = new SystemLoginUser(1L, false, "admin", null, RoleInfo.EMPTY_ROLE, 1L);
        restricted.setPasswordChangeRequired(true);
        when(adminLoginUserFactory.loadByUserId(1L)).thenReturn(restricted);
        com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException error = org.junit.jupiter.api.Assertions
                .assertThrows(
                        com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException.class,
                        () -> tokenService.rotateRefreshToken("refresh"));
        assertEquals(com.lesofn.archforge.infrastructure.auth.errors.AdminAuthErrorCode.PASSWORD_CHANGE_REQUIRED.getCode(),
                error.getErrorInfo().getCode());
        verify(sets, org.mockito.Mockito.never()).add(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers
                .anyString());
        verify(values, org.mockito.Mockito.never()).getAndDelete(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + "refresh");
        verify(values, org.mockito.Mockito.never()).getAndDelete(UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX +
                "refresh");
    }

    @Test
    void eligibleRefreshStillRotatesOnlyOnceAfterThePrechecks() {
        SystemLoginUser user = new SystemLoginUser(1L, false, "admin", null, RoleInfo.EMPTY_ROLE, 1L);
        when(values.get(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + "refresh")).thenReturn("1").thenReturn(null);
        when(values.get(UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX + "refresh")).thenReturn("current-state");
        when(values.getAndDelete(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + "refresh")).thenReturn("1").thenReturn(
                null);
        when(values.getAndDelete(UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX + "refresh")).thenReturn("current-state");
        when(adminLoginUserFactory.loadByUserId(1L)).thenReturn(user);
        TokenService.TokenPair tokens = tokenService.rotateRefreshToken("refresh");
        assertNotNull(tokens.accessToken());
        assertNotNull(tokens.refreshToken());
        org.junit.jupiter.api.Assertions.assertThrows(com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException.class,
                () -> tokenService.rotateRefreshToken("refresh"));
        verify(values).getAndDelete(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + "refresh");
    }

    @Test
    void removeRefreshTokenDeletesCache() {
        tokenService.removeRefreshToken("refresh");
        verify(values).getAndDelete(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + "refresh");
    }

    @Test
    void getExpireSecondsReturnsConfiguredValue() {
        assertEquals(604800L, tokenService.getExpireSeconds());
    }
}

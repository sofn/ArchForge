package com.lesofn.archforge.infrastructure.auth.service;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import static org.mockito.ArgumentMatchers.any;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

@ExtendWith(MockitoExtension.class)
class UserSessionRevokerTest {
    @Mock
    private StringRedisTemplate redis;
    @Mock
    private SetOperations<String, String> sets;
    @Mock
    private SessionTokenCoordinator coordinator;
    private SaTokenDao previousDao;

    @BeforeEach
    void setUp() {
        when(coordinator.withUserLock(any(), any())).thenAnswer(invocation -> {
            Supplier<?> action = invocation.getArgument(1);
            return action.get();
        });
        previousDao = SaManager.getSaTokenDao();
        SaManager.setSaTokenDao(new SaTokenDaoDefaultImpl());
    }

    @AfterEach
    void tearDown() {
        SaManager.setSaTokenDao(previousDao);
    }

    @Test
    void revokesRefreshTokensFromBothRealms() {
        when(redis.opsForSet()).thenReturn(sets);
        when(sets.members(UserSessionRevoker.WEB_USER_REFRESH_TOKENS_KEY_PREFIX + "7")).thenReturn(Set.of("web"));
        when(sets.members(UserSessionRevoker.ADMIN_USER_REFRESH_TOKENS_KEY_PREFIX + "7")).thenReturn(Set.of("admin"));

        new UserSessionRevoker(redis, coordinator).revokeAll(7L);

        verify(redis).delete(UserSessionRevoker.WEB_REFRESH_TOKEN_KEY_PREFIX + "web");
        verify(redis).delete(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + "admin");
        verify(redis).delete(UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX + "admin");
        verify(redis).delete(UserSessionRevoker.WEB_USER_REFRESH_TOKENS_KEY_PREFIX + "7");
        verify(redis).delete(UserSessionRevoker.ADMIN_USER_REFRESH_TOKENS_KEY_PREFIX + "7");
    }

    /** Original Web revocation regression remains in place alongside the Admin coverage. */
    @Test
    void revokingAUserDropsEveryRefreshTokenTheyHold() {
        when(redis.opsForSet()).thenReturn(sets);
        when(sets.members("web-refresh-tokens:7")).thenReturn(Set.of("abc"));
        new UserSessionRevoker(redis, coordinator).revokeAll(7L);
        verify(redis).delete("web-refresh-token:abc");
        verify(redis).delete("web-refresh-tokens:7");
    }

}

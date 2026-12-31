package com.lesofn.archforge.infrastructure.auth.service;

import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.infrastructure.auth.stp.StpWebUtil;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Ends everything a user is logged in with — after their password changed. Lives here because both servers need it:
 * an admin resets the password of an account that is logged in on the C-end.
 */
@Service
@RequiredArgsConstructor
public class UserSessionRevoker {

    /** C-end refresh token → user id. */
    public static final String WEB_REFRESH_TOKEN_KEY_PREFIX = "web-refresh-token:";
    /** User id → the refresh tokens that user holds. */
    public static final String WEB_USER_REFRESH_TOKENS_KEY_PREFIX = "web-refresh-tokens:";

    /** Admin refresh tokens use a separate indexed namespace; legacy tokens are intentionally rejected. */
    public static final String ADMIN_REFRESH_TOKEN_KEY_PREFIX = "admin-refresh-token:";
    public static final String ADMIN_USER_REFRESH_TOKENS_KEY_PREFIX = "admin-refresh-tokens:";
    public static final String ADMIN_REFRESH_SECURITY_KEY_PREFIX = "admin-refresh-security:";

    private final StringRedisTemplate redisTemplate;
    private final SessionTokenCoordinator coordinator;

    public void revokeAll(Long userId) {
        coordinator.withUserLock(userId, () -> {
            revokeUnderLock(userId);
            return true;
        });
    }

    private void revokeUnderLock(Long userId) {
        // sys_user is one table for both realms
        StpAdminUtil.STP_LOGIC.logout(userId);
        StpWebUtil.STP_LOGIC.logout(userId);
        // a refresh token mints new access tokens, so it goes too
        revokeRefreshTokens(userId, WEB_REFRESH_TOKEN_KEY_PREFIX, WEB_USER_REFRESH_TOKENS_KEY_PREFIX);
        revokeRefreshTokens(userId, ADMIN_REFRESH_TOKEN_KEY_PREFIX, ADMIN_USER_REFRESH_TOKENS_KEY_PREFIX);
    }

    private void revokeRefreshTokens(Long userId, String tokenPrefix, String indexPrefix) {
        Set<String> tokens = redisTemplate.opsForSet().members(indexPrefix + userId);
        if (tokens != null) {
            tokens.forEach(token -> {
                redisTemplate.delete(tokenPrefix + token);
                if (ADMIN_REFRESH_TOKEN_KEY_PREFIX.equals(tokenPrefix)) {
                    redisTemplate.delete(ADMIN_REFRESH_SECURITY_KEY_PREFIX + token);
                }
            });
        }
        redisTemplate.delete(indexPrefix + userId);
    }
}

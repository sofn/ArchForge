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

    private final StringRedisTemplate redisTemplate;

    public void revokeAll(Long userId) {
        // sys_user is one table for both realms
        StpAdminUtil.STP_LOGIC.logout(userId);
        StpWebUtil.STP_LOGIC.logout(userId);
        // a refresh token mints new access tokens, so it goes too
        Set<String> tokens = redisTemplate.opsForSet().members(WEB_USER_REFRESH_TOKENS_KEY_PREFIX + userId);
        if (tokens != null) {
            tokens.forEach(token -> redisTemplate.delete(WEB_REFRESH_TOKEN_KEY_PREFIX + token));
        }
        redisTemplate.delete(WEB_USER_REFRESH_TOKENS_KEY_PREFIX + userId);
    }
}

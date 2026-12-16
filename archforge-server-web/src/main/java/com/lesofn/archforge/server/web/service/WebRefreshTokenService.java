package com.lesofn.archforge.server.web.service;

import org.jspecify.annotations.Nullable;
import com.lesofn.archforge.user.api.errors.AdminUserException;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class WebRefreshTokenService {

    private final StringRedisTemplate redisTemplate;
    private final ArchForgeProperties properties;

    private static final String REFRESH_TOKEN_KEY_PREFIX = "web-refresh-token:";
    private static final String USER_TOKENS_KEY_PREFIX = "web-refresh-tokens:";

    public String createRefreshToken(Long userId) {
        String refreshToken = UUID.randomUUID().toString().replace("-", "");
        Duration lifetime = Duration.ofSeconds(properties.getToken().getRefreshTimeout());
        redisTemplate.opsForValue().set(REFRESH_TOKEN_KEY_PREFIX + refreshToken, String.valueOf(userId), lifetime);
        // the user's tokens, so that a password change can revoke them all
        redisTemplate.opsForSet().add(USER_TOKENS_KEY_PREFIX + userId, refreshToken);
        redisTemplate.expire(USER_TOKENS_KEY_PREFIX + userId, lifetime);
        return refreshToken;
    }

    public Long validateRefreshToken(@Nullable String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new AdminUserException("refresh token 无效或已过期");
        }
        // one step: a token read and deleted separately could be spent twice
        String userIdValue = redisTemplate.opsForValue().getAndDelete(REFRESH_TOKEN_KEY_PREFIX + refreshToken);
        if (userIdValue == null || userIdValue.isBlank()) {
            throw new AdminUserException("refresh token 无效或已过期");
        }
        try {
            long userId = Long.parseLong(userIdValue);
            redisTemplate.opsForSet().remove(USER_TOKENS_KEY_PREFIX + userId, refreshToken);
            return userId;
        } catch (NumberFormatException e) {
            throw new AdminUserException("refresh token 无效或已过期");
        }
    }

    /** Drops every refresh token of the user — after a password change or reset. */
    public void revokeAll(Long userId) {
        Set<String> tokens = redisTemplate.opsForSet().members(USER_TOKENS_KEY_PREFIX + userId);
        if (tokens != null) {
            tokens.forEach(token -> redisTemplate.delete(REFRESH_TOKEN_KEY_PREFIX + token));
        }
        redisTemplate.delete(USER_TOKENS_KEY_PREFIX + userId);
    }

    public void removeRefreshToken(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return;
        }
        String userId = redisTemplate.opsForValue().getAndDelete(REFRESH_TOKEN_KEY_PREFIX + refreshToken);
        if (userId != null) {
            redisTemplate.opsForSet().remove(USER_TOKENS_KEY_PREFIX + userId, refreshToken);
        }
    }
}

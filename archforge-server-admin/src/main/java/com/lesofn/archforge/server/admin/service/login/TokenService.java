package com.lesofn.archforge.server.admin.service.login;

import com.lesofn.archforge.common.auth.SystemLoginUser;
import org.jspecify.annotations.Nullable;
import com.lesofn.archforge.infrastructure.auth.stp.LoginSessionKeys;
import com.lesofn.archforge.infrastructure.auth.stp.StpAdminUtil;
import com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker;
import com.lesofn.archforge.infrastructure.auth.service.SessionTokenCoordinator;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthErrorCode;
import java.util.function.Supplier;
import java.util.Objects;
import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import java.time.Duration;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class TokenService {

    private final StringRedisTemplate redisTemplate;
    private final ArchForgeProperties properties;
    private final SessionTokenCoordinator coordinator;
    private final AdminLoginUserFactory adminLoginUserFactory;
    private final com.lesofn.archforge.server.admin.service.user.TotpService totpService;

    public String createTokenAndPutUserInCache(SystemLoginUser loginUser) {
        loginUser.setPassword(null);
        StpAdminUtil.login(loginUser.getUserId());
        StpAdminUtil.getSession().set(LoginSessionKeys.LOGIN_USER, loginUser);
        StpAdminUtil.getSession().set(LoginSessionKeys.USERNAME, loginUser.getUsername());
        return StpAdminUtil.getTokenValue();
    }

    public String createRefreshToken(SystemLoginUser loginUser) {
        String refreshToken = UUID.randomUUID().toString().replace("-", "");
        Duration lifetime = Duration.ofSeconds(properties.getToken().getRefreshTimeout());
        Long userId = loginUser.getUserId();
        String securityStamp = totpService.securityStamp(userId);
        redisTemplate.opsForValue().set(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + refreshToken,
                String.valueOf(userId), lifetime);
        redisTemplate.opsForValue().set(UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX + refreshToken,
                securityStamp, lifetime);
        redisTemplate.opsForSet().add(UserSessionRevoker.ADMIN_USER_REFRESH_TOKENS_KEY_PREFIX + userId, refreshToken);
        redisTemplate.expire(UserSessionRevoker.ADMIN_USER_REFRESH_TOKENS_KEY_PREFIX + userId, lifetime);
        return refreshToken;
    }

    public @Nullable SystemLoginUser getLoginUserByRefreshToken(String refreshToken) {
        RefreshIdentity identity = consumeRefreshIdentity(refreshToken);
        return identity == null ? null : reloadRefreshUser(identity.userId(), identity.securityStamp());
    }

    private @Nullable RefreshIdentity consumeRefreshIdentity(String refreshToken) {
        // Atomic consume: an old refresh token cannot be replayed or exchanged concurrently twice.
        String userId = redisTemplate.opsForValue().getAndDelete(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX +
                refreshToken);
        if (userId == null) {
            return null;
        }
        String securityStamp = redisTemplate.opsForValue().getAndDelete(UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX +
                refreshToken);
        redisTemplate.opsForSet().remove(UserSessionRevoker.ADMIN_USER_REFRESH_TOKENS_KEY_PREFIX + userId, refreshToken);
        return new RefreshIdentity(userId, securityStamp);
    }

    private @Nullable SystemLoginUser reloadRefreshUser(String userId, @Nullable String securityStamp) {
        try {
            if (securityStamp == null || !securityStamp.equals(totpService.securityStamp(Long.parseLong(userId)))) {
                return null;
            }
            return adminLoginUserFactory.loadByUserId(Long.parseLong(userId));
        } catch (Exception e) {
            log.warn("Failed to reload login user for refresh token, userId={}", userId, e);
            return null;
        }
    }

    private record RefreshIdentity(String userId, @Nullable String securityStamp) {
    }

    public void removeRefreshToken(String refreshToken) {
        String userId = redisTemplate.opsForValue().getAndDelete(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX +
                refreshToken);
        redisTemplate.delete(UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX + refreshToken);
        if (userId != null) {
            redisTemplate.opsForSet().remove(UserSessionRevoker.ADMIN_USER_REFRESH_TOKENS_KEY_PREFIX + userId, refreshToken);
        }
    }

    public <T> T withUserLock(Long userId, Supplier<T> action) {
        return coordinator.withUserLock(userId, action);
    }

    public record TokenPair(String accessToken, String refreshToken) {
    }

    public TokenPair rotateRefreshToken(String refreshToken) {
        String userId = redisTemplate.opsForValue().get(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + refreshToken);
        if (userId == null) {
            throw new AdminAuthException(AdminAuthErrorCode.TOKEN_INVALID);
        }
        return withUserLock(Long.parseLong(userId), () -> {
            String securityStamp = redisTemplate.opsForValue().get(UserSessionRevoker.ADMIN_REFRESH_SECURITY_KEY_PREFIX +
                    refreshToken);
            SystemLoginUser user = reloadRefreshUser(userId, securityStamp);
            if (user == null) {
                throw new AdminAuthException(AdminAuthErrorCode.TOKEN_INVALID);
            }
            if (user.isPasswordChangeRequired()) {
                throw new AdminAuthException(AdminAuthErrorCode.PASSWORD_CHANGE_REQUIRED);
            }
            RefreshIdentity consumed = consumeRefreshIdentity(refreshToken);
            if (consumed == null || !userId.equals(consumed.userId()) || !Objects.equals(securityStamp, consumed
                    .securityStamp())) {
                throw new AdminAuthException(AdminAuthErrorCode.TOKEN_INVALID);
            }
            return new TokenPair(createTokenAndPutUserInCache(user), createRefreshToken(user));
        });
    }

    public long getExpireSeconds() {
        long timeout = StpAdminUtil.getTokenTimeout();
        if (timeout > 0) {
            return timeout;
        }
        return 604800L;
    }

    public void removeToken(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        StpAdminUtil.STP_LOGIC.logoutByTokenValue(token);
    }
}

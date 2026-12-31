package com.lesofn.archforge.server.admin.service.login;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.common.auth.SystemLoginUser;
import com.lesofn.archforge.common.persistence.testsupport.AbstractIntegrationTest;
import com.lesofn.archforge.infrastructure.auth.service.SessionTokenCoordinator;
import com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker;
import com.lesofn.archforge.infrastructure.auth.errors.AdminAuthException;
import com.lesofn.archforge.server.admin.Application;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

@SpringBootTest(classes = Application.class, properties = "arch-forge.scheduler.enabled=false")
class SessionTokenCoordinatorIntegrationTest extends AbstractIntegrationTest {
    @Autowired
    private SessionTokenCoordinator coordinator;
    @Autowired
    private TokenService tokens;
    @Autowired
    private UserSessionRevoker revoker;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private com.lesofn.archforge.user.api.service.SysUserService users;
    @Autowired
    private org.springframework.security.crypto.password.PasswordEncoder encoder;

    @Test
    void realRefreshWaitingBehindRevocationCannotMintReplacementTokens() throws Exception {
        Long userId = persistedUserId("refresh");
        SystemLoginUser user = new SystemLoginUser(userId, false, "refresh-fixture", null, null, null);
        String refresh = tokens.createRefreshToken(user);
        CountDownLatch attempted = new CountDownLatch(1);
        CountDownLatch completed = new CountDownLatch(1);
        try (ExecutorService workers = Executors.newSingleThreadExecutor()) {
            Future<TokenService.TokenPair> rotation = coordinator.withUserLock(userId, () -> {
                Future<TokenService.TokenPair> result = workers.submit(() -> {
                    attempted.countDown();
                    try {
                        return tokens.rotateRefreshToken(refresh);
                    } finally {
                        completed.countDown();
                    }
                });
                await(attempted);
                try {
                    assertFalse(completed.await(300, TimeUnit.MILLISECONDS));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(interrupted);
                }
                assertNotNull(redis.opsForValue().get(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + refresh));
                revoker.revokeAll(userId);
                return result;
            });
            ExecutionException failure = assertThrows(ExecutionException.class, () -> rotation.get(10, TimeUnit.SECONDS));
            assertTrue(failure.getCause() instanceof AdminAuthException);
            assertNull(redis.opsForValue().get(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + refresh));
            assertFalse(Boolean.TRUE.equals(redis.hasKey(UserSessionRevoker.ADMIN_USER_REFRESH_TOKENS_KEY_PREFIX + userId)));
        } finally {
            revoker.revokeAll(userId);
        }
    }

    @Test
    void revocationWaitsForAnInFlightIssuerAndRemovesItsRefreshToken() throws Exception {
        Long userId = persistedUserId("lock");
        SystemLoginUser user = new SystemLoginUser(userId, false, "lock-fixture", null, null, null);
        CountDownLatch issued = new CountDownLatch(1);
        CountDownLatch finishIssuance = new CountDownLatch(1);
        CountDownLatch revocationStarted = new CountDownLatch(1);
        CountDownLatch revoked = new CountDownLatch(1);
        try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
            Future<String> issuer = workers.submit(() -> coordinator.withUserLock(userId, () -> {
                String token = tokens.createRefreshToken(user);
                issued.countDown();
                await(finishIssuance);
                return token;
            }));
            assertTrue(issued.await(5, TimeUnit.SECONDS));
            Future<?> reset = workers.submit(() -> {
                revocationStarted.countDown();
                revoker.revokeAll(userId);
                revoked.countDown();
            });
            try {
                assertTrue(revocationStarted.await(5, TimeUnit.SECONDS));
                assertFalse(revoked.await(100, TimeUnit.MILLISECONDS));
            } finally {
                finishIssuance.countDown();
            }
            String token = issuer.get(10, TimeUnit.SECONDS);
            reset.get(10, TimeUnit.SECONDS);
            assertNull(redis.opsForValue().get(UserSessionRevoker.ADMIN_REFRESH_TOKEN_KEY_PREFIX + token));
            assertFalse(Boolean.TRUE.equals(redis.hasKey(UserSessionRevoker.ADMIN_USER_REFRESH_TOKENS_KEY_PREFIX + userId)));
        } finally {
            finishIssuance.countDown();
            revoker.revokeAll(userId);
        }
    }

    private Long persistedUserId(String prefix) {
        com.lesofn.archforge.user.api.domain.SysUser persisted = new com.lesofn.archforge.user.api.domain.SysUser();
        persisted.setUsername(prefix + "." + UUID.randomUUID().toString().substring(0, 8));
        persisted.setNickname("Lock fixture");
        persisted.changePassword(encoder.encode("Fixture-Passw0rd"));
        return users.create(persisted).getUserId();
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Fixture did not release the issuer");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }
}

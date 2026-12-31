package com.lesofn.archforge.server.admin.service.login;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lesofn.archforge.common.auth.SystemLoginUser;
import com.lesofn.archforge.common.persistence.testsupport.AbstractIntegrationTest;
import com.lesofn.archforge.infrastructure.auth.service.SessionTokenCoordinator;
import com.lesofn.archforge.infrastructure.auth.service.UserSessionRevoker;
import com.lesofn.archforge.server.admin.Application;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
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

    @Test
    void revocationWaitsForAnInFlightIssuerAndRemovesItsRefreshToken() throws Exception {
        Long userId = 900_000L + Math.abs(UUID.randomUUID().getLeastSignificantBits() % 100_000L);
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

package com.lesofn.archforge.infrastructure.auth.service;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

@ExtendWith(MockitoExtension.class)
class UserSessionRevokerTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private SetOperations<String, String> setOps;

    /** A refresh token mints new access tokens: logging the sessions out without dropping it revokes nothing. */
    @Test
    void revokingAUserDropsEveryRefreshTokenTheyHold() {
        when(redisTemplate.opsForSet()).thenReturn(setOps);
        when(setOps.members("web-refresh-tokens:7")).thenReturn(Set.of("abc"));

        new UserSessionRevoker(redisTemplate).revokeAll(7L);

        verify(redisTemplate).delete("web-refresh-token:abc");
        verify(redisTemplate).delete("web-refresh-tokens:7");
    }
}

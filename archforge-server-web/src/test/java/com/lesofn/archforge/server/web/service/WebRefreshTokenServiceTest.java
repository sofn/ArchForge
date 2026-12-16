package com.lesofn.archforge.server.web.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.lesofn.archforge.infrastructure.config.ArchForgeProperties;
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

@ExtendWith(MockitoExtension.class)
class WebRefreshTokenServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOps;

    @Mock
    private SetOperations<String, String> setOps;

    private WebRefreshTokenService service;

    @BeforeEach
    void setUp() {
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        lenient().when(redisTemplate.opsForSet()).thenReturn(setOps);
        service = new WebRefreshTokenService(redisTemplate, new ArchForgeProperties());
    }

    @Test
    void validateRejectsBlankToken() {
        assertThrows(RuntimeException.class, () -> service.validateRefreshToken(" "));
        assertThrows(RuntimeException.class, () -> service.validateRefreshToken(null));
    }

    /** A refresh token that dies with the access token can never refresh anything. */
    @Test
    void aRefreshTokenHasItsOwnLongerLifetime() {
        service.createRefreshToken(7L);

        verify(valueOps).set(anyString(), eq("7"), eq(Duration.ofDays(30)));
    }

    /** Read-then-delete let two requests spend the same token. */
    @Test
    void aRefreshTokenIsSpentInOneStep() {
        when(valueOps.getAndDelete("web-refresh-token:abc")).thenReturn("7");

        assertEquals(7L, service.validateRefreshToken("abc"));
    }

    @Test
    void revokingAUserDropsEveryRefreshTokenTheyHold() {
        when(setOps.members("web-refresh-tokens:7")).thenReturn(Set.of("abc"));

        service.revokeAll(7L);

        verify(redisTemplate).delete("web-refresh-token:abc");
        verify(redisTemplate).delete("web-refresh-tokens:7");
    }
}

package com.lesofn.archforge.infrastructure.db.redis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.BoundSetOperations;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;

class RedisUtilTest {

    @Test
    @SuppressWarnings("unchecked")
    void setCacheListInvokesCollectionOverloadRatherThanVarargsNesting() {
        RedisTemplate<Object, Object> template = mock(RedisTemplate.class);
        ListOperations<Object, Object> listOps = mock(ListOperations.class);
        when(template.opsForList()).thenReturn(listOps);
        when(listOps.rightPushAll(eq("k"), anyCollection())).thenReturn(3L);

        RedisUtil redisUtil = new RedisUtil(template);
        long pushed = redisUtil.setCacheList("k", List.of("a", "b", "c"));

        assertEquals(3L, pushed);
        ArgumentCaptor<Collection<Object>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(listOps).rightPushAll(eq("k"), captor.capture());
        assertEquals(List.of("a", "b", "c"), List.copyOf(captor.getValue()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void setCacheListReturnsZeroForEmptyListWithoutCallingRedis() {
        RedisTemplate<Object, Object> template = mock(RedisTemplate.class);
        ListOperations<Object, Object> listOps = mock(ListOperations.class);
        when(template.opsForList()).thenReturn(listOps);

        RedisUtil redisUtil = new RedisUtil(template);
        assertEquals(0L, redisUtil.setCacheList("k", List.of()));
        verify(listOps, never()).rightPushAll(eq("k"), anyCollection());
    }

    @Test
    @SuppressWarnings("unchecked")
    void expireHandlesNullReturnWithoutNpe() {
        RedisTemplate<Object, Object> template = mock(RedisTemplate.class);
        when(template.expire(eq("k"), any(Duration.class))).thenReturn(null);

        RedisUtil redisUtil = new RedisUtil(template);
        assertFalse(redisUtil.expire("k", 60L));
    }

    @Test
    @SuppressWarnings("unchecked")
    void setCacheSetIssuesSingleSaddCall() {
        RedisTemplate<Object, Object> template = mock(RedisTemplate.class);
        BoundSetOperations<Object, Object> setOps = mock(BoundSetOperations.class);
        when(template.boundSetOps("s")).thenReturn(setOps);

        RedisUtil redisUtil = new RedisUtil(template);
        redisUtil.setCacheSet("s", Set.of("a", "b", "c"));

        verify(setOps, times(1)).add(any(Object[].class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void keysRejectsBlankPatternAndReturnsEmptySetWhenExecuteReturnsNull() {
        RedisTemplate<Object, Object> template = mock(RedisTemplate.class);
        when(template.execute(any(RedisCallback.class))).thenReturn(null);

        RedisUtil redisUtil = new RedisUtil(template);
        assertThrows(IllegalArgumentException.class, () -> redisUtil.keys("   "));
        Collection<String> keys = redisUtil.keys("session:*");
        assertTrue(keys.isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void deleteObjectHandlesNullOrEmptyCollectionAndSetCacheObjectRejectsNullTimeout() {
        RedisTemplate<Object, Object> template = mock(RedisTemplate.class);
        RedisUtil redisUtil = new RedisUtil(template);

        assertEquals(0L, redisUtil.deleteObject((Collection<String>) null));
        assertEquals(0L, redisUtil.deleteObject(List.of()));
        verify(template, never()).delete(anyCollection());

        assertThrows(IllegalArgumentException.class,
                () -> redisUtil.setCacheObject("k", "v", null, java.util.concurrent.TimeUnit.SECONDS));
        assertThrows(IllegalArgumentException.class,
                () -> redisUtil.setCacheObject("k", "v", 10, null));
    }
}

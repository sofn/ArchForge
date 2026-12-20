package com.lesofn.archforge.infrastructure.db.redis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.ListOperations;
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
}

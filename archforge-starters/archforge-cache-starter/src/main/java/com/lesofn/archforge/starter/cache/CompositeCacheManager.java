package com.lesofn.archforge.starter.cache;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.jspecify.annotations.Nullable;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.data.redis.cache.RedisCacheManager;

/**
 * Two-level composite cache manager (L1 Caffeine + L2 Redis).
 */
public class CompositeCacheManager implements CacheManager {

    private final @Nullable CaffeineCacheManager caffeineCacheManager;
    private final @Nullable RedisCacheManager redisCacheManager;
    private final @Nullable CacheSyncBroadcaster broadcaster;
    private final ConcurrentMap<String, Cache> caches = new ConcurrentHashMap<>();

    public CompositeCacheManager(@Nullable CaffeineCacheManager caffeineCacheManager,
            @Nullable RedisCacheManager redisCacheManager,
            @Nullable CacheSyncBroadcaster broadcaster) {
        this.caffeineCacheManager = caffeineCacheManager;
        this.redisCacheManager = redisCacheManager;
        this.broadcaster = broadcaster;
    }

    @Override
    public @Nullable Cache getCache(String name) {
        return caches.computeIfAbsent(name, cacheName -> {
            Cache caffeineCache = caffeineCacheManager != null ? caffeineCacheManager.getCache(cacheName) : null;
            Cache redisCache = redisCacheManager != null ? redisCacheManager.getCache(cacheName) : null;
            if (caffeineCache == null && redisCache == null) {
                return null;
            }
            return new CompositeCache(cacheName, caffeineCache, redisCache, broadcaster);
        });
    }

    @Override
    public Collection<String> getCacheNames() {
        Set<String> names = new LinkedHashSet<>();
        if (caffeineCacheManager != null) {
            names.addAll(caffeineCacheManager.getCacheNames());
        }
        if (redisCacheManager != null) {
            names.addAll(redisCacheManager.getCacheNames());
        }
        return names;
    }
}

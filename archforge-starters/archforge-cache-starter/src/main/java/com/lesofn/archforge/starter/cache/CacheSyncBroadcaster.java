package com.lesofn.archforge.starter.cache;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;
import org.redisson.api.listener.MessageListener;
import org.redisson.client.codec.Codec;
import org.redisson.codec.TypedJsonJackson3Codec;
import org.springframework.cache.Cache;
import org.springframework.cache.caffeine.CaffeineCacheManager;

/**
 * Keeps the L1 (Caffeine) tier coherent across instances.
 *
 * <p>
 * Every L1-affecting mutation is published on a Redis topic; each instance evicts its own
 * L1 on receipt and ignores its own messages so there is no broadcast loop. The shared L2
 * (Redis) tier is not touched on receipt. Unknown cache names are ignored so a pub/sub message
 * can never allocate unbounded dynamic L1 caches.
 */
@Slf4j
public class CacheSyncBroadcaster {

    private static final String DEFAULT_TOPIC = "arch:cache:l1-invalidation";
    /** Explicit non-polymorphic JSON codec pinned to {@link CacheInvalidationMessage} (no Kryo/JavaSerializer). */
    static final Codec TOPIC_CODEC = new TypedJsonJackson3Codec(CacheInvalidationMessage.class);

    private final RedissonClient redissonClient;
    private final CaffeineCacheManager caffeineCacheManager;
    private final String topicName;
    private final String instanceId = UUID.randomUUID().toString();
    private volatile @Nullable Integer listenerId;

    public CacheSyncBroadcaster(RedissonClient redissonClient, CaffeineCacheManager caffeineCacheManager) {
        this(redissonClient, caffeineCacheManager, "");
    }

    public CacheSyncBroadcaster(RedissonClient redissonClient, CaffeineCacheManager caffeineCacheManager,
            String namespacePrefix) {
        this.redissonClient = redissonClient;
        this.caffeineCacheManager = caffeineCacheManager;
        this.topicName = namespacePrefix == null || namespacePrefix.isBlank()
                ? DEFAULT_TOPIC
                : namespacePrefix + ":" + DEFAULT_TOPIC;
    }

    @PostConstruct
    public void subscribe() {
        RTopic topic = redissonClient.getTopic(topicName, TOPIC_CODEC);
        this.listenerId = topic.addListener(CacheInvalidationMessage.class,
                (MessageListener<CacheInvalidationMessage>) (channel, msg) -> {
                    if (msg == null || instanceId.equals(msg.getOrigin())) {
                        return;
                    }
                    applyLocally(msg);
                });
        log.info("[arch-cache] L1 invalidation broadcaster subscribed on '{}' (instance {})", topicName, instanceId);
    }

    @PreDestroy
    public void unsubscribe() {
        Integer id = this.listenerId;
        if (id != null) {
            this.listenerId = null;
            try {
                redissonClient.getTopic(topicName, TOPIC_CODEC).removeListener(id);
            } catch (Exception e) {
                log.debug("[arch-cache] Failed to remove L1 invalidation listener {}: {}", id, e.getMessage());
            }
        }
    }

    /** Evict a single key from every instance's L1. */
    public void broadcastEvict(String cacheName, Object key) {
        publish(new CacheInvalidationMessage(instanceId, cacheName, key, false));
    }

    /** Clear an entire named cache's L1 on every instance. */
    public void broadcastClear(String cacheName) {
        publish(new CacheInvalidationMessage(instanceId, cacheName, null, true));
    }

    private void publish(CacheInvalidationMessage msg) {
        try {
            redissonClient.getTopic(topicName, TOPIC_CODEC).publish(msg);
        } catch (Exception e) {
            log.warn("[arch-cache] Failed to broadcast L1 invalidation for cache '{}': {}",
                    msg.getCacheName(), e.getMessage());
        }
    }

    void applyLocally(CacheInvalidationMessage msg) {
        String cacheName = msg.getCacheName();
        if (cacheName == null || cacheName.isBlank()) {
            return;
        }
        // Only invalidate caches already materialized on this node; never let a pub/sub message
        // dynamically allocate unbounded CaffeineCache instances.
        if (!caffeineCacheManager.getCacheNames().contains(cacheName)) {
            return;
        }
        Cache l1 = caffeineCacheManager.getCache(cacheName);
        if (l1 == null) {
            return;
        }
        if (msg.isClear()) {
            l1.clear();
        } else {
            Object key = msg.getKey();
            if (key != null) {
                l1.evict(key);
            }
        }
    }
}

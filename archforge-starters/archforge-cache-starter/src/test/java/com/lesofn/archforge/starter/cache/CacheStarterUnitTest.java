package com.lesofn.archforge.starter.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.redisson.codec.TypedJsonJackson3Codec;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;

class CacheStarterUnitTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(CacheAutoConfiguration.class));

    @Test
    void broadcasterUsesExplicitNonPolymorphicJsonCodec() {
        assertThat(CacheSyncBroadcaster.TOPIC_CODEC).isInstanceOf(TypedJsonJackson3Codec.class);
    }

    @Test
    void contextStartsWhenL2AndRedissonAreDisabled() {
        contextRunner
                .withPropertyValues("arch-forge.cache.composite.l2-enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(CacheManager.class)).isInstanceOf(CompositeCacheManager.class);
                    assertThat(context).hasSingleBean(CaffeineCacheManager.class);
                    assertThat(context).doesNotHaveBean("redisCacheManager");
                    assertThat(context).doesNotHaveBean(CacheSyncBroadcaster.class);
                });
    }

    @Test
    void contextStartsWhenL1IsDisabled() {
        contextRunner
                .withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class))
                .withPropertyValues("arch-forge.cache.composite.l1-enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(CacheManager.class)).isInstanceOf(CompositeCacheManager.class);
                    assertThat(context).doesNotHaveBean(CaffeineCacheManager.class);
                    assertThat(context).hasBean("redisCacheManager");
                });
    }

    @Test
    void compositeCachePutNullEvictsL2InsteadOfThrowingIllegalArgumentException() {
        CaffeineCacheManager l1Manager = new CaffeineCacheManager();
        l1Manager.setAllowNullValues(true);
        Cache l1 = java.util.Objects.requireNonNull(l1Manager.getCache("demo"));

        Cache l2 = mock(Cache.class);
        doThrow(new IllegalArgumentException("Cache does not allow null values"))
                .when(l2).put(any(), isNull());

        CompositeCache composite = new CompositeCache("demo", l1, l2, null);

        assertDoesNotThrow(() -> composite.put("missing-key", null));
        verify(l2).evict("missing-key");
        Cache.ValueWrapper wrapper = composite.get("missing-key");
        assertThat(wrapper).isNotNull();
        assertThat(java.util.Objects.requireNonNull(wrapper).get()).isNull();
    }

    @Test
    void broadcasterIgnoresUnknownCacheNamesWithoutAllocatingNewL1Caches() {
        CaffeineCacheManager l1Manager = new CaffeineCacheManager();
        l1Manager.getCache("known");
        org.redisson.api.RedissonClient redisson = mock(org.redisson.api.RedissonClient.class);
        CacheSyncBroadcaster broadcaster = new CacheSyncBroadcaster(redisson, l1Manager, "svc");

        broadcaster.applyLocally(new CacheInvalidationMessage("other", "attacker-cache-1", "k", false));
        broadcaster.applyLocally(new CacheInvalidationMessage("other", "", "k", false));

        assertThat(l1Manager.getCacheNames()).containsExactly("known");
    }

    @Test
    void compositeCacheDefersL1MutationUntilTransactionCommitAndDropsOnRollback() {
        CaffeineCacheManager l1Manager = new CaffeineCacheManager();
        Cache l1 = java.util.Objects.requireNonNull(l1Manager.getCache("tx"));
        Cache l2 = mock(Cache.class);
        CompositeCache composite = new CompositeCache("tx", l1, l2, null);

        org.springframework.transaction.support.TransactionSynchronizationManager.initSynchronization();
        try {
            composite.put("k1", "v1");
            // Not yet committed -> L1 must not observe uncommitted value
            assertThat(l1.get("k1")).isNull();
        } finally {
            org.springframework.transaction.support.TransactionSynchronizationManager.clearSynchronization();
        }
        // Rolled back -> L1 still clean
        assertThat(l1.get("k1")).isNull();
    }

    @Test
    void compositeCacheCoversCommitClearEvictPutIfAbsentAndL1OnlyLoader() {
        CaffeineCacheManager l1Manager = new CaffeineCacheManager();
        Cache l1 = java.util.Objects.requireNonNull(l1Manager.getCache("ops"));
        CompositeCache l1Only = new CompositeCache("ops", l1, null, null);

        assertThat(l1Only.get("loader-key", () -> "loaded")).isEqualTo("loaded");
        assertThat(l1Only.get("loader-key", String.class)).isEqualTo("loaded");
        assertThat(l1Only.putIfAbsent("loader-key", "other")).isNotNull();
        assertThat(l1Only.putIfAbsent("new-key", "v2")).isNull();
        assertThat(l1Only.evictIfPresent("new-key")).isTrue();
        assertThat(l1Only.invalidate()).isTrue();
        l1Only.clear();

        org.springframework.mock.env.MockEnvironment env = new org.springframework.mock.env.MockEnvironment()
                .withProperty("spring.application.name", "archforge-admin");
        CacheProperties props = new CacheProperties();
        assertThat(CacheAutoConfiguration.resolveNamespace(props, env)).isEqualTo("archforge-admin");
        props.setKeyPrefix("custom");
        assertThat(CacheAutoConfiguration.resolveNamespace(props, env)).isEqualTo("custom");
        java.time.Duration base = java.time.Duration.ofSeconds(60);
        java.time.Duration jittered = CacheAutoConfiguration.applyJitter(base, 0.1);
        assertThat(jittered).isBetween(base, base.plusSeconds(6));
        assertThat(CacheAutoConfiguration.applyJitter(base, 0.0)).isEqualTo(base);
    }
}

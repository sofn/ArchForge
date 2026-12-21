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
}

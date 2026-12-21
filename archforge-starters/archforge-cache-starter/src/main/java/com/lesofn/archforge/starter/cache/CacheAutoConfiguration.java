package com.lesofn.archforge.starter.cache;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.lesofn.archforge.starter.redisson.RedisJsonSerializers;
import com.lesofn.archforge.starter.redisson.RedissonAutoConfiguration;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

/**
 * Auto-configuration for the L1 (Caffeine) + L2 (Redis) composite cache.
 */
@AutoConfiguration(after = {
        RedissonAutoConfiguration.class, DataRedisAutoConfiguration.class
})
@ConditionalOnProperty(prefix = "arch-forge.cache.composite", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(CacheProperties.class)
@EnableCaching
public class CacheAutoConfiguration {

    @Bean("caffeineCacheManager")
    @ConditionalOnProperty(prefix = "arch-forge.cache.composite", name = "l1-enabled", havingValue = "true",
            matchIfMissing = true)
    @ConditionalOnMissingBean(name = "caffeineCacheManager")
    public CaffeineCacheManager caffeineCacheManager(CacheProperties cacheProperties) {
        CaffeineCacheManager manager = new CaffeineCacheManager();
        manager.setCaffeine(Caffeine.newBuilder()
                .initialCapacity(cacheProperties.getCaffeineInitialCapacity())
                .maximumSize(cacheProperties.getCaffeineMaximumSize())
                .expireAfterWrite(cacheProperties.getCaffeineExpireAfterWrite()));
        manager.setAllowNullValues(true);
        return manager;
    }

    @Bean("redisCacheManager")
    @ConditionalOnBean(RedisConnectionFactory.class)
    @ConditionalOnProperty(prefix = "arch-forge.cache.composite", name = "l2-enabled", havingValue = "true",
            matchIfMissing = true)
    @ConditionalOnMissingBean(name = "redisCacheManager")
    public RedisCacheManager redisCacheManager(RedisConnectionFactory connectionFactory,
            CacheProperties cacheProperties, Environment env) {
        GenericJacksonJsonRedisSerializer valueSerializer = RedisJsonSerializers.safeJson(
                cacheProperties.getAllowedTypePrefixes());

        String namespace = resolveNamespace(cacheProperties, env);
        Duration baseTtl = cacheProperties.getRedisTtl();
        double jitterRatio = Math.clamp(cacheProperties.getRedisTtlJitterRatio(), 0.0, 0.5);

        RedisCacheConfiguration config = RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl((key, value) -> applyJitter(baseTtl, jitterRatio))
                .computePrefixWith(cacheName -> namespace.isEmpty()
                        ? cacheName + "::"
                        : namespace + ":" + cacheName + "::")
                .serializeKeysWith(RedisSerializationContext.SerializationPair.fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(valueSerializer))
                .disableCachingNullValues();

        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(config)
                .transactionAware()
                .build();
    }

    @Bean
    @ConditionalOnBean({
            RedissonClient.class, CaffeineCacheManager.class
    })
    @ConditionalOnProperty(prefix = "arch-forge.cache.composite", name = "l1-enabled", havingValue = "true",
            matchIfMissing = true)
    @ConditionalOnMissingBean(CacheSyncBroadcaster.class)
    public CacheSyncBroadcaster cacheSyncBroadcaster(RedissonClient redissonClient,
            CaffeineCacheManager caffeineCacheManager, CacheProperties cacheProperties, Environment env) {
        return new CacheSyncBroadcaster(redissonClient, caffeineCacheManager, resolveNamespace(cacheProperties, env));
    }

    @Bean
    @Primary
    @ConditionalOnMissingBean(name = "cacheManager")
    public CacheManager cacheManager(ObjectProvider<CaffeineCacheManager> caffeineCacheManager,
            ObjectProvider<RedisCacheManager> redisCacheManager,
            ObjectProvider<CacheSyncBroadcaster> cacheSyncBroadcaster) {
        return new CompositeCacheManager(caffeineCacheManager.getIfAvailable(), redisCacheManager
                .getIfAvailable(), cacheSyncBroadcaster.getIfAvailable());
    }

    static String resolveNamespace(CacheProperties properties, Environment env) {
        String configured = properties.getKeyPrefix();
        if (configured != null && !configured.isBlank()) {
            return configured.trim();
        }
        String appName = env.getProperty("spring.application.name");
        return appName != null ? appName.trim() : "";
    }

    static Duration applyJitter(Duration baseTtl, double jitterRatio) {
        if (jitterRatio <= 0.0 || baseTtl.isZero() || baseTtl.isNegative()) {
            return baseTtl;
        }
        long baseMillis = baseTtl.toMillis();
        long maxExtra = Math.max(1L, Math.round(baseMillis * jitterRatio));
        return Duration.ofMillis(baseMillis + ThreadLocalRandom.current().nextLong(maxExtra + 1));
    }
}

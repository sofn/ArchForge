package com.lesofn.archforge.starter.lock;

import com.lesofn.archforge.starter.lock.aspect.DistributedLockAspect;
import com.lesofn.archforge.starter.redisson.RedissonAutoConfiguration;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * Auto-configuration for distributed locking.
 */
@AutoConfiguration(after = RedissonAutoConfiguration.class)
@ConditionalOnProperty(prefix = "arch-forge.lock", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnBean(RedissonClient.class)
public class DistributedLockAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(DistributedLockAspect.class)
    public DistributedLockAspect distributedLockAspect(RedissonClient redissonClient) {
        return new DistributedLockAspect(redissonClient);
    }

    @Bean
    @ConditionalOnMissingBean(DistributedLockService.class)
    public DistributedLockService distributedLockService(RedissonClient redissonClient) {
        return new DistributedLockService(redissonClient);
    }
}

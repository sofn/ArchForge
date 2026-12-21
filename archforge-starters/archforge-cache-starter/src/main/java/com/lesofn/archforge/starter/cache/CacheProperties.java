package com.lesofn.archforge.starter.cache;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for the composite L1/L2 cache.
 */
@Setter
@Getter
@ConfigurationProperties(prefix = "arch-forge.cache.composite")
public class CacheProperties {

    /** Whether the composite cache manager is enabled. */
    private boolean enabled = true;

    /** Whether L1 (Caffeine) cache is enabled. */
    private boolean l1Enabled = true;

    /** Whether L2 (Redis) cache is enabled. */
    private boolean l2Enabled = true;

    /** Caffeine initial capacity. */
    private int caffeineInitialCapacity = 128;

    /** Caffeine maximum size. */
    private long caffeineMaximumSize = 1024;

    /** Caffeine expire-after-write duration. */
    private Duration caffeineExpireAfterWrite = Duration.ofMinutes(5);

    /** Redis L2 default entry TTL. */
    private Duration redisTtl = Duration.ofMinutes(30);

    /** Optional random jitter fraction (0.0–0.5) applied to Redis L2 TTL to prevent synchronized cache avalanches. */
    private double redisTtlJitterRatio = 0.1;

    /**
     * Optional Redis key & invalidation topic namespace prefix. Defaults to {@code spring.application.name}
     * when blank so multiple services sharing a Redis DB never collide.
     */
    private String keyPrefix = "";

    /**
     * Extra class-name prefixes (for example "com.acme.order.") whose types may be restored from the L2 cache.
     * Project types, collections, maps, numbers, strings and java.time values are always allowed; any other class
     * the stored JSON names through its type marker is refused.
     */
    private List<String> allowedTypePrefixes = new ArrayList<>();
}

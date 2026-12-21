package com.lesofn.archforge.starter.redisson;

import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.redisson.config.Config;
import org.redisson.config.SingleServerConfig;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

/**
 * Manual Redisson auto-configuration.
 *
 * <p>
 * Redisson's Spring Boot starter is based on Boot 3.x and is removed/incompatible with Boot 4.x,
 * so we create {@link RedissonClient} directly. When a {@link LettuceConnectionFactory} is
 * available (e.g. a Testcontainers-backed factory in the test profile) we reuse its standalone
 * connection settings (host, port, database, TLS, username, password) instead of only static YAML.
 *
 * <p>
 * Default codec is pinned to {@link StringCodec#INSTANCE} rather than Redisson's default
 * {@code Kryo5Codec} (which falls back to {@code JavaSerializer} / {@code ObjectInputStream});
 * structured payloads such as pub/sub topics must pass an explicit non-polymorphic codec.
 */
@AutoConfiguration(after = DataRedisAutoConfiguration.class)
@ConditionalOnBean(RedisConnectionFactory.class)
@ConditionalOnProperty(prefix = "arch-forge.redisson", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RedissonAutoConfiguration {

    @Bean(destroyMethod = "shutdown")
    @ConditionalOnMissingBean(RedissonClient.class)
    public RedissonClient redissonClient(RedisConnectionFactory connectionFactory, Environment env) {
        return Redisson.create(buildConfig(connectionFactory, env));
    }

    static Config buildConfig(RedisConnectionFactory connectionFactory, Environment env) {
        String host;
        int port;
        int database;
        @Nullable
        String username;
        @Nullable
        String password;
        boolean ssl;

        if (connectionFactory instanceof LettuceConnectionFactory lettuce) {
            RedisStandaloneConfiguration standalone = lettuce.getStandaloneConfiguration();
            host = standalone.getHostName();
            port = standalone.getPort();
            database = standalone.getDatabase();
            username = firstNonBlank(standalone.getUsername(), env.getProperty("spring.data.redis.username"));
            password = resolvePassword(standalone.getPassword(), env);
            ssl = lettuce.isUseSsl() || isSslEnabled(env);
        } else {
            host = env.getProperty("spring.data.redis.host", "127.0.0.1");
            port = env.getProperty("spring.data.redis.port", Integer.class, 6379);
            database = env.getProperty("spring.data.redis.database", Integer.class, 0);
            username = env.getProperty("spring.data.redis.username");
            password = env.getProperty("spring.data.redis.password");
            ssl = isSslEnabled(env);
        }

        Duration timeout = env.getProperty("spring.data.redis.timeout", Duration.class, Duration.ofSeconds(5));
        int timeoutMs = (int) timeout.toMillis();

        Config config = new Config();
        config.setCodec(StringCodec.INSTANCE);
        SingleServerConfig serverConfig = config.useSingleServer();
        String protocol = ssl ? "rediss://" : "redis://";
        serverConfig.setAddress(protocol + host + ":" + port)
                .setDatabase(database)
                .setConnectTimeout(timeoutMs)
                .setTimeout(timeoutMs)
                .setRetryAttempts(3)
                .setConnectionMinimumIdleSize(2)
                .setConnectionPoolSize(16);
        if (username != null && !username.isBlank()) {
            config.setUsername(username);
        }
        if (password != null && !password.isBlank()) {
            config.setPassword(password);
        }
        return config;
    }

    private static boolean isSslEnabled(Environment env) {
        Boolean sslEnabled = env.getProperty("spring.data.redis.ssl.enabled", Boolean.class);
        if (sslEnabled != null) {
            return sslEnabled;
        }
        Boolean legacySsl = env.getProperty("spring.data.redis.ssl", Boolean.class);
        if (legacySsl != null) {
            return legacySsl;
        }
        String url = env.getProperty("spring.data.redis.url");
        return url != null && url.startsWith("rediss://");
    }

    private static @Nullable String resolvePassword(RedisPassword standalonePassword, Environment env) {
        if (standalonePassword.isPresent()) {
            char[] chars = standalonePassword.get();
            if (chars.length > 0) {
                return new String(chars);
            }
        }
        return env.getProperty("spring.data.redis.password");
    }

    private static @Nullable String firstNonBlank(@Nullable String primary, @Nullable String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        return fallback != null && !fallback.isBlank() ? fallback : null;
    }
}

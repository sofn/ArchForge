package com.lesofn.archforge.starter.redisson;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.redisson.client.codec.StringCodec;
import org.redisson.config.Config;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.JdkSerializationRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.mock.env.MockEnvironment;

class RedissonAutoConfigurationUnitTest {

    @Test
    void buildConfigUsesStringCodecAndReadsSpringBoot4SslAndAclProperties() {
        RedisConnectionFactory factory = mock(RedisConnectionFactory.class);
        MockEnvironment env = new MockEnvironment()
                .withProperty("spring.data.redis.host", "redis.internal")
                .withProperty("spring.data.redis.port", "6380")
                .withProperty("spring.data.redis.database", "3")
                .withProperty("spring.data.redis.username", "acl-user")
                .withProperty("spring.data.redis.password", "acl-pass")
                .withProperty("spring.data.redis.ssl.enabled", "true");

        Config config = RedissonAutoConfiguration.buildConfig(factory, env);

        assertInstanceOf(StringCodec.class, config.getCodec());
        assertEquals("rediss://redis.internal:6380", config.useSingleServer().getAddress());
        assertEquals(3, config.useSingleServer().getDatabase());
        assertEquals("acl-user", config.getUsername());
        assertEquals("acl-pass", config.getPassword());
    }

    @Test
    void buildConfigSyncsStandaloneDatabaseSslAndCredentialsFromLettuce() {
        RedisStandaloneConfiguration standalone = new RedisStandaloneConfiguration("10.0.0.5", 6381);
        standalone.setDatabase(5);
        standalone.setUsername("lettuce-user");
        standalone.setPassword("lettuce-pass");
        LettuceClientConfiguration clientConfig = LettuceClientConfiguration.builder().useSsl().build();
        LettuceConnectionFactory lettuce = new LettuceConnectionFactory(standalone, clientConfig);

        Config config = RedissonAutoConfiguration.buildConfig(lettuce, new MockEnvironment());

        assertInstanceOf(StringCodec.class, config.getCodec());
        assertEquals("rediss://10.0.0.5:6381", config.useSingleServer().getAddress());
        assertEquals(5, config.useSingleServer().getDatabase());
        assertEquals("lettuce-user", config.getUsername());
        assertEquals("lettuce-pass", config.getPassword());
    }

    @Test
    void safeRedisTemplatePostProcessorReplacesJdkSerializerButPreservesStringRedisTemplate() {
        BeanPostProcessor processor = SafeRedisTemplateAutoConfiguration.safeRedisTemplateSerializerPostProcessor();

        RedisTemplate<Object, Object> defaultTemplate = new RedisTemplate<>();
        defaultTemplate.setConnectionFactory(mock(RedisConnectionFactory.class));
        defaultTemplate.afterPropertiesSet();
        assertInstanceOf(JdkSerializationRedisSerializer.class, defaultTemplate.getValueSerializer());

        processor.postProcessBeforeInitialization(defaultTemplate, "redisTemplate");
        assertInstanceOf(StringRedisSerializer.class, defaultTemplate.getKeySerializer());
        assertInstanceOf(GenericJacksonJsonRedisSerializer.class, defaultTemplate.getValueSerializer());
        assertInstanceOf(GenericJacksonJsonRedisSerializer.class, defaultTemplate.getHashValueSerializer());

        StringRedisTemplate stringTemplate = new StringRedisTemplate();
        stringTemplate.setConnectionFactory(mock(RedisConnectionFactory.class));
        stringTemplate.afterPropertiesSet();
        processor.postProcessBeforeInitialization(stringTemplate, "stringRedisTemplate");
        assertTrue(stringTemplate.getValueSerializer() instanceof StringRedisSerializer);
    }
}

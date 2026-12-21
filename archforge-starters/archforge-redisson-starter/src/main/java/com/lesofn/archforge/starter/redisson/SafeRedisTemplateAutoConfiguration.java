package com.lesofn.archforge.starter.redisson;

import java.util.List;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.JdkSerializationRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import tools.jackson.databind.ObjectMapper;

/**
 * Replaces Spring Boot's default {@link JdkSerializationRedisSerializer} on {@code RedisTemplate<Object, Object>}
 * with {@link StringRedisSerializer} keys and allow-listed {@link RedisJsonSerializers#safeJson} values across
 * every server (both {@code server-admin} and {@code server-web}).
 *
 * <p>
 * Custom {@link RedisTemplate} beans that already configure non-JDK serializers (such as {@code server-admin}'s
 * {@code RedisConfig}) and {@link StringRedisTemplate} are left untouched.
 */
@AutoConfiguration(after = DataRedisAutoConfiguration.class)
@ConditionalOnClass({
        RedisTemplate.class, GenericJacksonJsonRedisSerializer.class, ObjectMapper.class
})
@ConditionalOnBean(RedisConnectionFactory.class)
public class SafeRedisTemplateAutoConfiguration {

    @Bean
    public static BeanPostProcessor safeRedisTemplateSerializerPostProcessor() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessBeforeInitialization(Object bean, String beanName) throws BeansException {
                if (bean instanceof RedisTemplate<?, ?> template && !(bean instanceof StringRedisTemplate)) {
                    boolean defaultIsJdk = template.getDefaultSerializer() == null || template
                            .getDefaultSerializer() instanceof JdkSerializationRedisSerializer;
                    boolean valueIsJdk = template.getValueSerializer() == null || template
                            .getValueSerializer() instanceof JdkSerializationRedisSerializer;
                    if (defaultIsJdk && valueIsJdk) {
                        GenericJacksonJsonRedisSerializer serializer = RedisJsonSerializers.safeJson(List.of());
                        StringRedisSerializer keySerializer = new StringRedisSerializer();
                        template.setDefaultSerializer(serializer);
                        template.setKeySerializer(keySerializer);
                        template.setValueSerializer(serializer);
                        template.setHashKeySerializer(keySerializer);
                        template.setHashValueSerializer(serializer);
                    }
                }
                return bean;
            }
        };
    }
}

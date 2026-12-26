package com.tomato.live.config;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

class RedisConfigTest {

    private RedisConfig config;

    @BeforeEach
    void setUp() {
        config = new RedisConfig();
    }

    @Test
    void createsRedisTemplate() {
        RedisConnectionFactory factory =
                mock(RedisConnectionFactory.class);

        RedisTemplate<String, Object> template =
                config.redisTemplate(factory);

        assertNotNull(template);
    }

    @Test
    void configuresConnectionFactory() {
        RedisConnectionFactory factory =
                mock(RedisConnectionFactory.class);

        RedisTemplate<String, Object> template =
                config.redisTemplate(factory);

        assertSame(factory, template.getConnectionFactory());
    }

    @Test
    void configuresStringKeySerializer() {
        RedisTemplate<String, Object> template =
                config.redisTemplate(mock(RedisConnectionFactory.class));

        assertInstanceOf(
                StringRedisSerializer.class,
                template.getKeySerializer()
        );
    }

    @Test
    void configuresJsonValueSerializer() {
        RedisTemplate<String, Object> template =
                config.redisTemplate(mock(RedisConnectionFactory.class));

        assertInstanceOf(
                GenericJackson2JsonRedisSerializer.class,
                template.getValueSerializer()
        );
    }

    @Test
    void configuresStringHashKeySerializer() {
        RedisTemplate<String, Object> template =
                config.redisTemplate(mock(RedisConnectionFactory.class));

        assertInstanceOf(
                StringRedisSerializer.class,
                template.getHashKeySerializer()
        );
    }

    @Test
    void configuresJsonHashValueSerializer() {
        RedisTemplate<String, Object> template =
                config.redisTemplate(mock(RedisConnectionFactory.class));

        assertInstanceOf(
                GenericJackson2JsonRedisSerializer.class,
                template.getHashValueSerializer()
        );
    }

    @Test
    void initializesTemplate() {
        RedisTemplate<String, Object> template =
                config.redisTemplate(mock(RedisConnectionFactory.class));

        assertDoesNotThrow(template::afterPropertiesSet);
    }
}
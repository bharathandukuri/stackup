package com.stackup.assessment_service.config;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class RedisConfigTest {

    private final RedisConfig redisConfig = new RedisConfig();

    @Test
    void redisTemplateUsesStringKeysAndJackson3JsonValues() {
        RedisConnectionFactory connectionFactory = mock(RedisConnectionFactory.class);
        ObjectMapper objectMapper = JsonMapper.builder().build();

        RedisTemplate<String, Object> template = redisConfig.redisTemplate(connectionFactory, objectMapper);

        assertThat(template.getConnectionFactory()).isSameAs(connectionFactory);
        assertThat(template.getKeySerializer()).isInstanceOf(StringRedisSerializer.class);
        assertThat(template.getHashKeySerializer()).isInstanceOf(StringRedisSerializer.class);
        assertThat(template.getValueSerializer()).isInstanceOf(GenericJacksonJsonRedisSerializer.class);
        assertThat(template.getHashValueSerializer()).isInstanceOf(GenericJacksonJsonRedisSerializer.class);
        assertThat(template.getDefaultSerializer()).isInstanceOf(GenericJacksonJsonRedisSerializer.class);

        @SuppressWarnings("unchecked")
        var valueSerializer = (GenericJacksonJsonRedisSerializer) template.getValueSerializer();
        SamplePayload payload = new SamplePayload(
                UUID.fromString("11111111-2222-3333-4444-555555555555"),
                "alice@example.com",
                Instant.parse("2026-12-20T04:00:00Z"),
                List.of("java", "redis"));

        byte[] serialized = valueSerializer.serialize(payload);
        String json = new String(serialized, StandardCharsets.UTF_8);

        assertThat(json)
                .contains("\"id\":\"11111111-2222-3333-4444-555555555555\"")
                .contains("\"email\":\"alice@example.com\"")
                .contains("\"createdAt\":\"2026-12-20T04:00:00Z\"")
                .doesNotContain("@class");

        Object deserialized = valueSerializer.deserialize(serialized);
        assertThat(deserialized).isInstanceOf(Map.class);
        SamplePayload roundTripped = objectMapper.convertValue(deserialized, SamplePayload.class);
        assertThat(roundTripped).isEqualTo(payload);
    }

    private record SamplePayload(UUID id, String email, Instant createdAt, List<String> tags) {
    }
}

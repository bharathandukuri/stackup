package com.stackup.assessment_service.common.redis;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisServiceTest {

    @Mock
    private RedisTemplate<String, Object> redisTemplate;

    @Mock
    private ValueOperations<String, Object> valueOperations;

    @Mock
    private HashOperations<String, Object, Object> hashOperations;

    @Mock
    private SetOperations<String, Object> setOperations;

    private RedisService redisService;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = JsonMapper.builder().build();
        redisService = new RedisService(redisTemplate, objectMapper);
    }

    @Test
    void setAndSetIfAbsentValidateKeysAndPositiveTtl() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        Duration ttl = Duration.ofMinutes(5);
        when(valueOperations.setIfAbsent("k:lock", "owner", ttl)).thenReturn(Boolean.TRUE);

        redisService.set("k:1", "v1");
        redisService.set("k:2", "v2", ttl);
        boolean acquired = redisService.setIfAbsent("k:lock", "owner", ttl);

        verify(valueOperations).set("k:1", "v1");
        verify(valueOperations).set("k:2", "v2", ttl);
        assertThat(acquired).isTrue();

        assertThatThrownBy(() -> redisService.set("  ", "v"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> redisService.set("k:3", "v", Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> redisService.setIfAbsent("k:4", "v", Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void getAndGetAndDeleteConvertLinkedHashMapsUsingJackson3() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        UUID id = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-20T04:10:00Z");
        Map<String, Object> rawObject = Map.of(
                "id", id.toString(),
                "name", "Assessment",
                "createdAt", now.toString());

        when(valueOperations.get("item:1")).thenReturn(rawObject);
        when(valueOperations.get("item:missing")).thenReturn(null);
        when(valueOperations.get("item:list")).thenReturn(List.of(rawObject));
        when(valueOperations.getAndDelete("item:once")).thenReturn(rawObject);

        assertThat(redisService.get("item:1", SampleDto.class))
                .contains(new SampleDto(id, "Assessment", now));
        assertThat(redisService.get("item:missing", SampleDto.class)).isEmpty();
        assertThat(redisService.get("item:list", new TypeReference<List<SampleDto>>() {}))
                .contains(List.of(new SampleDto(id, "Assessment", now)));
        assertThat(redisService.getAndDelete("item:once", SampleDto.class))
                .contains(new SampleDto(id, "Assessment", now));
    }

    @Test
    void countersAndKeyLifecycleMethodsHandleNullSafeReturns() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.increment("counter:1", 1L)).thenReturn(1L);
        when(valueOperations.increment("counter:1", 5L)).thenReturn(6L);
        when(valueOperations.increment("counter:1", -1L)).thenReturn(5L);
        when(redisTemplate.hasKey("counter:1")).thenReturn(Boolean.TRUE);
        when(redisTemplate.delete("counter:1")).thenReturn(Boolean.TRUE);
        when(redisTemplate.delete(List.of("a", "b"))).thenReturn(2L);
        when(redisTemplate.expire("k:1", Duration.ofSeconds(30))).thenReturn(Boolean.TRUE);
        when(redisTemplate.getExpire("k:1", TimeUnit.SECONDS)).thenReturn(25L);
        when(redisTemplate.getExpire("k:no-ttl", TimeUnit.SECONDS)).thenReturn(-1L);
        when(redisTemplate.getExpire("k:missing", TimeUnit.SECONDS)).thenReturn(-2L);

        assertThat(redisService.increment("counter:1")).isEqualTo(1L);
        assertThat(redisService.increment("counter:1", 5L)).isEqualTo(6L);
        assertThat(redisService.decrement("counter:1")).isEqualTo(5L);
        assertThat(redisService.exists("counter:1")).isTrue();
        assertThat(redisService.delete("counter:1")).isTrue();
        assertThat(redisService.delete(List.of())).isZero();
        assertThat(redisService.delete(List.of("a", "b"))).isEqualTo(2L);
        assertThat(redisService.expire("k:1", Duration.ofSeconds(30))).isTrue();
        assertThat(redisService.getTtl("k:1")).contains(Duration.ofSeconds(25));
        assertThat(redisService.getTtl("k:no-ttl")).isEmpty();
        assertThat(redisService.getTtl("k:missing")).isEmpty();
    }

    @Test
    void hashOperationsConvertTypedEntriesAndSkipEmptyBulkPut() {
        when(redisTemplate.opsForHash()).thenReturn(hashOperations);
        UUID id = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-20T04:15:00Z");
        SampleDto dto = new SampleDto(id, "Quiz", now);
        Map<String, Object> rawDto = Map.of(
                "id", id.toString(),
                "name", "Quiz",
                "createdAt", now.toString());
        Map<Object, Object> entries = new LinkedHashMap<>();
        entries.put("first", rawDto);

        when(hashOperations.get("h:1", "first")).thenReturn(rawDto);
        when(hashOperations.entries("h:1")).thenReturn(entries);
        when(hashOperations.hasKey("h:1", "first")).thenReturn(Boolean.TRUE);
        when(hashOperations.delete("h:1", "first")).thenReturn(1L);

        redisService.putHash("h:1", "first", dto);
        redisService.putHashAll("h:1", Map.of());
        redisService.putHashAll("h:1", Map.of("second", dto));

        verify(hashOperations).put("h:1", "first", dto);
        verify(hashOperations).putAll("h:1", Map.of("second", dto));
        assertThat(redisService.getHash("h:1", "first", SampleDto.class)).contains(dto);
        assertThat(redisService.getHashAll("h:1", SampleDto.class)).containsEntry("first", dto);
        assertThat(redisService.hasHashKey("h:1", "first")).isTrue();
        assertThat(redisService.deleteHashKeys("h:1", "first")).isEqualTo(1L);
        assertThat(redisService.deleteHashKeys("h:1")).isZero();
    }

    @Test
    void setOperationsConvertMembersAndHandleEmptyInputs() {
        assertThat(redisService.addToSet("s:1")).isZero();
        assertThat(redisService.removeFromSet("s:1")).isZero();
        verifyNoInteractions(redisTemplate);

        when(redisTemplate.opsForSet()).thenReturn(setOperations);
        when(setOperations.add("s:1", "alpha", "beta")).thenReturn(2L);
        when(setOperations.members("s:1")).thenReturn(Set.of("alpha", "beta"));
        when(setOperations.isMember("s:1", "alpha")).thenReturn(Boolean.TRUE);
        when(setOperations.remove("s:1", "alpha")).thenReturn(1L);

        assertThat(redisService.addToSet("s:1", "alpha", "beta")).isEqualTo(2L);
        assertThat(redisService.getSetMembers("s:1", String.class)).containsExactlyInAnyOrder("alpha", "beta");
        assertThat(redisService.isSetMember("s:1", "alpha")).isTrue();
        assertThat(redisService.removeFromSet("s:1", "alpha")).isEqualTo(1L);
    }

    private record SampleDto(UUID id, String name, Instant createdAt) {
    }
}

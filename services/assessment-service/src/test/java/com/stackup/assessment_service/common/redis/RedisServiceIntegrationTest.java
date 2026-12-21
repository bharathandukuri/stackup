package com.stackup.assessment_service.common.redis;

import com.stackup.assessment_service.testsupport.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.core.type.TypeReference;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RedisServiceIntegrationTest extends AbstractIntegrationTest {

    private static final String TEST_PREFIX = "test:redis:";

    @Autowired
    private RedisService redisService;

    @AfterEach
    void cleanupTestKeys() {
        Set<String> keys = stringRedisTemplate.keys(TEST_PREFIX + "*");
        if (keys != null && !keys.isEmpty()) {
            stringRedisTemplate.delete(keys);
        }
    }

    @Test
    void storesAndReadsRecordsAsCleanJsonWithJackson3() {
        String key = TEST_PREFIX + "session";
        CachedItem item = new CachedItem(
                UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"),
                "Backend Quiz",
                Instant.parse("2026-12-20T04:30:00Z"),
                List.of("spring", "redis"));

        redisService.set(key, item, Duration.ofMinutes(5));

        String rawJson = stringRedisTemplate.opsForValue().get(key);
        assertThat(rawJson)
                .isNotNull()
                .contains("\"title\":\"Backend Quiz\"")
                .contains("\"createdAt\":\"2026-12-20T04:30:00Z\"")
                .doesNotContain("@class");

        assertThat(redisService.exists(key)).isTrue();
        assertThat(redisService.getTtl(key)).isPresent();
        assertThat(redisService.get(key, CachedItem.class)).contains(item);
        assertThat(redisService.getAndDelete(key, CachedItem.class)).contains(item);
        assertThat(redisService.exists(key)).isFalse();
    }

    @Test
    void supportsGenericCollectionsSetIfAbsentAndCounters() {
        String listKey = TEST_PREFIX + "items";
        String lockKey = TEST_PREFIX + "lock";
        String counterKey = TEST_PREFIX + "counter";

        List<CachedItem> items = List.of(
                new CachedItem(UUID.randomUUID(), "One", Instant.parse("2026-12-20T04:31:00Z"), List.of("a")),
                new CachedItem(UUID.randomUUID(), "Two", Instant.parse("2026-12-20T04:32:00Z"), List.of("b")));
        redisService.set(listKey, items, Duration.ofMinutes(5));

        assertThat(redisService.get(listKey, new TypeReference<List<CachedItem>>() {}))
                .contains(items);

        assertThat(redisService.setIfAbsent(lockKey, "node-1", Duration.ofMinutes(1))).isTrue();
        assertThat(redisService.setIfAbsent(lockKey, "node-2", Duration.ofMinutes(1))).isFalse();

        assertThat(redisService.increment(counterKey)).isEqualTo(1L);
        assertThat(redisService.increment(counterKey, 4L)).isEqualTo(5L);
        assertThat(redisService.decrement(counterKey)).isEqualTo(4L);
        assertThat(redisService.get(counterKey, Long.class)).contains(4L);
        assertThat(redisService.getTtl(counterKey)).isEmpty();
        assertThat(redisService.expire(counterKey, Duration.ofMinutes(2))).isTrue();
        assertThat(redisService.getTtl(counterKey)).isPresent();
    }

    @Test
    void supportsHashAndSetOperationsEndToEnd() {
        String hashKey = TEST_PREFIX + "hash";
        String setKey = TEST_PREFIX + "set";

        CachedItem item1 = new CachedItem(UUID.randomUUID(), "Alpha", Instant.parse("2026-12-20T04:33:00Z"), List.of());
        CachedItem item2 = new CachedItem(UUID.randomUUID(), "Beta", Instant.parse("2026-12-20T04:34:00Z"), List.of("x"));

        redisService.putHash(hashKey, "one", item1);
        redisService.putHashAll(hashKey, Map.of("two", item2));

        assertThat(redisService.hasHashKey(hashKey, "one")).isTrue();
        assertThat(redisService.getHash(hashKey, "one", CachedItem.class)).contains(item1);
        assertThat(redisService.getHashAll(hashKey, CachedItem.class))
                .containsEntry("one", item1)
                .containsEntry("two", item2);
        assertThat(redisService.deleteHashKeys(hashKey, "one")).isEqualTo(1L);
        assertThat(redisService.hasHashKey(hashKey, "one")).isFalse();

        assertThat(redisService.addToSet(setKey, "java", "spring", "redis")).isEqualTo(3L);
        assertThat(redisService.isSetMember(setKey, "spring")).isTrue();
        assertThat(redisService.getSetMembers(setKey, String.class))
                .containsExactlyInAnyOrder("java", "spring", "redis");
        assertThat(redisService.removeFromSet(setKey, "java")).isEqualTo(1L);
        assertThat(redisService.isSetMember(setKey, "java")).isFalse();
    }

    private record CachedItem(UUID id, String title, Instant createdAt, List<String> tags) {
    }
}

package com.stackup.assessment_service.common.redis;

import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Shared service for typed Redis key-value, hash, set, and TTL operations
 * backed by Jackson 3 JSON serialization.
 */
@Service
public class RedisService {

    private final RedisTemplate<String, Object> redisTemplate;
    private final ObjectMapper objectMapper;

    public RedisService(RedisTemplate<String, Object> redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public void set(String key, Object value) {
        requireKey(key);
        redisTemplate.opsForValue().set(key, value);
    }

    public void set(String key, Object value, Duration ttl) {
        requireKey(key);
        requirePositiveTtl(ttl);
        redisTemplate.opsForValue().set(key, value, ttl);
    }

    public boolean setIfAbsent(String key, Object value, Duration ttl) {
        requireKey(key);
        requirePositiveTtl(ttl);
        return Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(key, value, ttl));
    }

    public <T> Optional<T> get(String key, Class<T> targetType) {
        requireKey(key);
        Assert.notNull(targetType, "Target type must not be null");
        Object raw = redisTemplate.opsForValue().get(key);
        return Optional.ofNullable(convertValue(raw, targetType));
    }

    public <T> Optional<T> get(String key, TypeReference<T> targetType) {
        requireKey(key);
        Assert.notNull(targetType, "Target type reference must not be null");
        Object raw = redisTemplate.opsForValue().get(key);
        return Optional.ofNullable(convertValue(raw, targetType));
    }

    public <T> Optional<T> getAndDelete(String key, Class<T> targetType) {
        requireKey(key);
        Assert.notNull(targetType, "Target type must not be null");
        Object raw = redisTemplate.opsForValue().getAndDelete(key);
        return Optional.ofNullable(convertValue(raw, targetType));
    }

    public <T> Optional<T> getAndDelete(String key, TypeReference<T> targetType) {
        requireKey(key);
        Assert.notNull(targetType, "Target type reference must not be null");
        Object raw = redisTemplate.opsForValue().getAndDelete(key);
        return Optional.ofNullable(convertValue(raw, targetType));
    }

    public long increment(String key) {
        return increment(key, 1L);
    }

    public long increment(String key, long delta) {
        requireKey(key);
        Long result = redisTemplate.opsForValue().increment(key, delta);
        return result != null ? result : 0L;
    }

    public long decrement(String key) {
        return increment(key, -1L);
    }

    public boolean exists(String key) {
        requireKey(key);
        return Boolean.TRUE.equals(redisTemplate.hasKey(key));
    }

    public boolean delete(String key) {
        requireKey(key);
        return Boolean.TRUE.equals(redisTemplate.delete(key));
    }

    public long delete(Collection<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return 0L;
        }
        Long deleted = redisTemplate.delete(keys);
        return deleted != null ? deleted : 0L;
    }

    public boolean expire(String key, Duration ttl) {
        requireKey(key);
        requirePositiveTtl(ttl);
        return Boolean.TRUE.equals(redisTemplate.expire(key, ttl));
    }

    public Optional<Duration> getTtl(String key) {
        requireKey(key);
        Long seconds = redisTemplate.getExpire(key, TimeUnit.SECONDS);
        if (seconds == null || seconds < 0) {
            return Optional.empty();
        }
        return Optional.of(Duration.ofSeconds(seconds));
    }

    public void putHash(String key, String hashKey, Object value) {
        requireKey(key);
        requireHashKey(hashKey);
        redisTemplate.opsForHash().put(key, hashKey, value);
    }

    public void putHashAll(String key, Map<String, ?> entries) {
        requireKey(key);
        if (entries == null || entries.isEmpty()) {
            return;
        }
        redisTemplate.opsForHash().putAll(key, entries);
    }

    public <T> Optional<T> getHash(String key, String hashKey, Class<T> targetType) {
        requireKey(key);
        requireHashKey(hashKey);
        Assert.notNull(targetType, "Target type must not be null");
        Object raw = redisTemplate.opsForHash().get(key, hashKey);
        return Optional.ofNullable(convertValue(raw, targetType));
    }

    public <T> Optional<T> getHash(String key, String hashKey, TypeReference<T> targetType) {
        requireKey(key);
        requireHashKey(hashKey);
        Assert.notNull(targetType, "Target type reference must not be null");
        Object raw = redisTemplate.opsForHash().get(key, hashKey);
        return Optional.ofNullable(convertValue(raw, targetType));
    }

    public <T> Map<String, T> getHashAll(String key, Class<T> valueType) {
        requireKey(key);
        Assert.notNull(valueType, "Value type must not be null");
        Map<Object, Object> rawEntries = redisTemplate.opsForHash().entries(key);
        if (rawEntries.isEmpty()) {
            return Map.of();
        }
        Map<String, T> result = new LinkedHashMap<>(rawEntries.size());
        for (Map.Entry<Object, Object> entry : rawEntries.entrySet()) {
            result.put(String.valueOf(entry.getKey()), convertValue(entry.getValue(), valueType));
        }
        return result;
    }

    public boolean hasHashKey(String key, String hashKey) {
        requireKey(key);
        requireHashKey(hashKey);
        return redisTemplate.opsForHash().hasKey(key, hashKey);
    }

    public long deleteHashKeys(String key, Object... hashKeys) {
        requireKey(key);
        if (hashKeys == null || hashKeys.length == 0) {
            return 0L;
        }
        Long removed = redisTemplate.opsForHash().delete(key, hashKeys);
        return removed != null ? removed : 0L;
    }

    public long addToSet(String key, Object... values) {
        requireKey(key);
        if (values == null || values.length == 0) {
            return 0L;
        }
        Long added = redisTemplate.opsForSet().add(key, values);
        return added != null ? added : 0L;
    }

    public long removeFromSet(String key, Object... values) {
        requireKey(key);
        if (values == null || values.length == 0) {
            return 0L;
        }
        Long removed = redisTemplate.opsForSet().remove(key, values);
        return removed != null ? removed : 0L;
    }

    public <T> Set<T> getSetMembers(String key, Class<T> elementType) {
        requireKey(key);
        Assert.notNull(elementType, "Element type must not be null");
        Set<Object> rawMembers = redisTemplate.opsForSet().members(key);
        if (rawMembers == null || rawMembers.isEmpty()) {
            return Set.of();
        }
        Set<T> result = new LinkedHashSet<>(rawMembers.size());
        for (Object member : rawMembers) {
            result.add(convertValue(member, elementType));
        }
        return result;
    }

    public boolean isSetMember(String key, Object value) {
        requireKey(key);
        return Boolean.TRUE.equals(redisTemplate.opsForSet().isMember(key, value));
    }

    private <T> T convertValue(Object raw, Class<T> targetType) {
        if (raw == null) {
            return null;
        }
        if (targetType.isInstance(raw)) {
            return targetType.cast(raw);
        }
        return objectMapper.convertValue(raw, targetType);
    }

    private <T> T convertValue(Object raw, TypeReference<T> targetType) {
        if (raw == null) {
            return null;
        }
        return objectMapper.convertValue(raw, targetType);
    }

    private void requireKey(String key) {
        Assert.hasText(key, "Redis key must not be blank");
    }

    private void requireHashKey(String hashKey) {
        Assert.hasText(hashKey, "Hash key must not be blank");
    }

    private void requirePositiveTtl(Duration ttl) {
        Assert.notNull(ttl, "TTL must not be null");
        Assert.isTrue(!ttl.isNegative() && !ttl.isZero(), "TTL must be positive");
    }
}

package com.lesofn.archforge.infrastructure.db.redis;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.BoundSetOperations;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.stereotype.Component;

/**
 * spring redis 工具类
 *
 * @author sofn
 */
@Component
public class RedisUtil {

    private final RedisTemplate<Object, Object> redisTemplate;

    public RedisUtil(@Qualifier("redisTemplate") RedisTemplate<Object, Object> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 缓存基本的对象，Integer、String、实体类等
     *
     * @param key 缓存的键值
     * @param value 缓存的值
     */
    public <T> void setCacheObject(final String key, final T value) {
        redisTemplate.opsForValue().set(key, value);
    }

    /**
     * 缓存基本的对象，Integer、String、实体类等
     *
     * @param key 缓存的键值
     * @param value 缓存的值
     * @param timeout 时间
     * @param timeUnit 时间颗粒度
     */
    public <T> void setCacheObject(
            final String key,
            final T value,
            final @org.jspecify.annotations.Nullable Integer timeout,
            final @org.jspecify.annotations.Nullable TimeUnit timeUnit) {
        if (timeout == null || timeUnit == null) {
            throw new IllegalArgumentException("Redis cache timeout and timeUnit must not be null");
        }
        redisTemplate.opsForValue().set(key, value, Duration.of(timeout, timeUnit.toChronoUnit()));
    }

    /**
     * 仅在键不存在时原子写入并设置过期时间（Redis SET NX PX/EX）。
     *
     * @param key Redis键
     * @param value 值
     * @param timeout 过期时间
     * @param timeUnit 时间单位
     * @return true=成功占位（之前不存在）；false=键已存在
     */
    public <T> boolean setIfAbsent(
            final String key, final T value, final long timeout, final TimeUnit timeUnit) {
        Boolean acquired = redisTemplate.opsForValue().setIfAbsent(
                key, value, Duration.of(timeout, timeUnit.toChronoUnit()));
        return Boolean.TRUE.equals(acquired);
    }

    /**
     * 设置有效时间
     *
     * @param key Redis键
     * @param timeout 超时时间
     * @return true=设置成功；false=设置失败
     */
    public boolean expire(final String key, final long timeout) {
        return Boolean.TRUE.equals(expire(key, timeout, TimeUnit.SECONDS));
    }

    /**
     * 设置有效时间
     *
     * @param key Redis键
     * @param timeout 超时时间
     * @param unit 时间单位
     * @return true=设置成功；false=设置失败
     */
    public Boolean expire(final String key, final long timeout, final TimeUnit unit) {
        return redisTemplate.expire(key, Duration.of(timeout, unit.toChronoUnit()));
    }

    /**
     * 获得缓存的基本对象。
     *
     * @param key 缓存键值
     * @return 缓存键值对应的数据
     */
    @SuppressWarnings({
            "unchecked", "TypeParameterUnusedInFormals"
    }) // 泛型仅作返回类型 cast 辅助
    public <T> T getCacheObject(final String key) {
        return (T) redisTemplate.opsForValue().get(key);
    }

    /** 删除单个对象 */
    public void deleteObject(final String key) {
        redisTemplate.delete(key);
    }

    /**
     * 删除集合对象
     *
     * @param collection 多个对象
     */
    public Long deleteObject(final @org.jspecify.annotations.Nullable Collection<String> collection) {
        if (collection == null || collection.isEmpty()) {
            return 0L;
        }
        Collection<Object> keys = new java.util.ArrayList<>(collection);
        return redisTemplate.delete(keys);
    }

    /**
     * 缓存List数据
     *
     * @param key 缓存的键值
     * @param dataList 待缓存的List数据
     * @return 缓存的对象
     */
    public <T> long setCacheList(final String key, final List<T> dataList) {
        if (dataList == null || dataList.isEmpty()) {
            return 0;
        }
        // Explicitly pass Collection<Object> so javac binds rightPushAll(key, Collection<Object>)
        // rather than the varargs rightPushAll(key, Object...) overload that would nest the List itself.
        Collection<Object> values = new java.util.ArrayList<>(dataList);
        Long count = redisTemplate.opsForList().rightPushAll(key, values);
        return count == null ? 0 : count;
    }

    /**
     * 获得缓存的list对象
     *
     * @param key 缓存的键值
     * @return 缓存键值对应的数据
     */
    @SuppressWarnings("unchecked")
    public <T> List<T> getCacheList(final String key) {
        return (List<T>) redisTemplate.opsForList().range(key, 0, -1);
    }

    /**
     * 缓存Set
     *
     * @param key 缓存键值
     * @param dataSet 缓存的数据
     * @return 缓存数据的对象
     */
    public <T> BoundSetOperations<Object, Object> setCacheSet(final String key, final Set<T> dataSet) {
        BoundSetOperations<Object, Object> setOperation = redisTemplate.boundSetOps(key);
        if (dataSet != null && !dataSet.isEmpty()) {
            setOperation.add(dataSet.toArray());
        }
        return setOperation;
    }

    /** 获得缓存的set */
    @SuppressWarnings("unchecked")
    public <T> Set<T> getCacheSet(final String key) {
        return (Set<T>) redisTemplate.opsForSet().members(key);
    }

    /** 缓存Map */
    public <T> void setCacheMap(final String key, final Map<String, T> dataMap) {
        if (dataMap != null) {
            redisTemplate.opsForHash().putAll(key, dataMap);
        }
    }

    /** 获得缓存的Map */
    @SuppressWarnings("unchecked")
    public <T> Map<String, T> getCacheMap(final String key) {
        return (Map<String, T>) (Map<?, ?>) redisTemplate.opsForHash().entries(key);
    }

    /**
     * 往Hash中存入数据
     *
     * @param key Redis键
     * @param hKey Hash键
     * @param value 值
     */
    public <T> void setCacheMapValue(final String key, final String hKey, final T value) {
        redisTemplate.opsForHash().put(key, hKey, value);
    }

    /**
     * 获取Hash中的数据
     *
     * @param key Redis键
     * @param hKey Hash键
     * @return Hash中的对象
     */
    @SuppressWarnings({
            "unchecked", "TypeParameterUnusedInFormals"
    }) // 泛型仅作返回类型 cast 辅助
    public <T> T getCacheMapValue(final String key, final String hKey) {
        return (T) redisTemplate.opsForHash().get(key, hKey);
    }

    /** 删除Hash中的数据 */
    public void delCacheMapValue(final String key, final String hKey) {
        redisTemplate.opsForHash().delete(key, hKey);
    }

    /**
     * 获取多个Hash中的数据
     *
     * @param key Redis键
     * @param hKeys Hash键集合
     * @return Hash对象集合
     */
    @SuppressWarnings("unchecked")
    public <T> List<T> getMultiCacheMapValue(final String key, final Collection<Object> hKeys) {
        return (List<T>) redisTemplate.opsForHash().multiGet(key, hKeys);
    }

    private static final int MAX_SCAN_KEYS = 10_000;

    /**
     * 使用 SCAN 命令迭代匹配 pattern 的键，避免 Redis KEYS 命令阻塞；最多返回 {@value #MAX_SCAN_KEYS} 个键。
     *
     * @param pattern 匹配模式（不能为空白）
     * @return 匹配的键集合（永不为 null）
     */
    public Collection<String> keys(final String pattern) {
        if (pattern == null || pattern.isBlank()) {
            throw new IllegalArgumentException("Redis key scan pattern must not be blank");
        }
        Collection<String> result = redisTemplate.execute(
                (RedisCallback<Collection<String>>) connection -> {
                    Set<String> keys = new HashSet<>();
                    ScanOptions options = ScanOptions.scanOptions()
                            .match(pattern)
                            .count(100)
                            .build();
                    try (Cursor<byte[]> cursor = connection.keyCommands().scan(options)) {
                        while (cursor.hasNext() && keys.size() < MAX_SCAN_KEYS) {
                            keys.add(new String(cursor.next(), StandardCharsets.UTF_8));
                        }
                    }
                    return keys;
                });
        return result != null ? result : java.util.Collections.emptySet();
    }
}

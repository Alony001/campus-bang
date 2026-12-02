package com.campus.bang.common;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * 极小的 TTL 缓存。
 *
 * 为什么不用 Caffeine：本项目要求「一个 jar、零中间件」，多一个依赖就多一份
 * 供应链与版本风险；这里只缓存「可以短暂不一致」的判断结果（如组织成员关系），
 * 需求就是 get + 过期 + 失效，不需要淘汰策略、统计和异步刷新。
 *
 * 边界：单机内存。多实例部署时各存各的，最长 TTL 内可能不一致；
 * 需要强一致时用 invalidate 主动清，或直接查库。
 */
public final class TtlCache<K, V> {

    private record Entry<V>(V value, long expireAt) {
    }

    private final long ttlMillis;
    private final int maxSize;
    /** accessOrder=true：读一次就把该条挪到队尾，队首即最久未使用，淘汰它 */
    private final java.util.LinkedHashMap<K, Entry<V>> store;

    public TtlCache(long ttlMillis, int maxSize) {
        this.ttlMillis = ttlMillis;
        this.maxSize = Math.max(1, maxSize);
        this.store = new java.util.LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(java.util.Map.Entry<K, Entry<V>> eldest) {
                return size() > TtlCache.this.maxSize;
            }
        };
    }

    public V get(K key, Supplier<V> loader) {
        long now = System.currentTimeMillis();
        synchronized (store) {
            Entry<V> hit = store.get(key);
            if (hit != null && hit.expireAt() > now) {
                return hit.value();
            }
            if (hit != null) {
                store.remove(key);
            }
        }
        V value = loader.get();
        if (value != null) {
            synchronized (store) {
                store.put(key, new Entry<>(value, now + ttlMillis));
            }
        }
        return value;
    }

    public void invalidate(K key) {
        synchronized (store) {
            store.remove(key);
        }
    }

    public void clear() {
        synchronized (store) {
            store.clear();
        }
    }

    public int size() {
        synchronized (store) {
            return store.size();
        }
    }
}

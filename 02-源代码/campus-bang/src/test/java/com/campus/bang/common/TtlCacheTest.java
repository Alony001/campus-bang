package com.campus.bang.common;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class TtlCacheTest {

    @Test
    void loadsOnceWithinTtl() {
        TtlCache<String, String> cache = new TtlCache<>(60_000, 100);
        AtomicInteger calls = new AtomicInteger();
        assertEquals("v", cache.get("k", () -> {
            calls.incrementAndGet();
            return "v";
        }));
        assertEquals("v", cache.get("k", () -> {
            calls.incrementAndGet();
            return "v2";
        }));
        assertEquals(1, calls.get(), "TTL 内不应重复加载");
    }

    @Test
    void reloadsAfterExpiry() throws Exception {
        TtlCache<String, String> cache = new TtlCache<>(30, 100);
        cache.get("k", () -> "old");
        Thread.sleep(60);
        assertEquals("new", cache.get("k", () -> "new"));
    }

    @Test
    void invalidateForcesReload() {
        TtlCache<String, String> cache = new TtlCache<>(60_000, 100);
        cache.get("k", () -> "old");
        cache.invalidate("k");
        assertEquals("new", cache.get("k", () -> "new"));
    }

    @Test
    void nullValueIsNotCached() {
        TtlCache<String, String> cache = new TtlCache<>(60_000, 100);
        AtomicInteger calls = new AtomicInteger();
        cache.get("k", () -> {
            calls.incrementAndGet();
            return null;
        });
        cache.get("k", () -> {
            calls.incrementAndGet();
            return null;
        });
        assertEquals(2, calls.get(), "空结果不缓存，避免把「查不到」固化成结论");
    }

    /** 满了淘汰最久未使用的那条，而不是整体清空 —— 整体清空会造成周期性回源抖动 */
    @Test
    void evictsLeastRecentlyUsedInsteadOfClearingAll() {
        TtlCache<Integer, Integer> cache = new TtlCache<>(60_000, 2);
        cache.get(1, () -> 1);
        cache.get(2, () -> 2);
        cache.get(1, () -> 1);          // 1 变成最近使用
        cache.get(3, () -> 3);          // 触发淘汰，应淘汰 2
        assertEquals(2, cache.size(), "容量上限保持");

        AtomicInteger reload1 = new AtomicInteger();
        cache.get(1, () -> {
            reload1.incrementAndGet();
            return 1;
        });
        assertEquals(0, reload1.get(), "最近使用的 1 应仍在缓存");

        AtomicInteger reload2 = new AtomicInteger();
        cache.get(2, () -> {
            reload2.incrementAndGet();
            return 2;
        });
        assertEquals(1, reload2.get(), "最久未使用的 2 应已被淘汰");
    }

    @Test
    void concurrentAccessDoesNotThrow() throws Exception {
        TtlCache<Integer, Integer> cache = new TtlCache<>(1000, 50);
        Thread[] threads = new Thread[8];
        for (int t = 0; t < threads.length; t++) {
            final int base = t * 20;
            threads[t] = new Thread(() -> {
                for (int i = 0; i < 500; i++) {
                    int key = base + (i % 30);
                    cache.get(key, () -> key);
                }
            });
            threads[t].start();
        }
        for (Thread thread : threads) {
            thread.join();
        }
        assertTrue(cache.size() <= 50);
    }
}

package com.campus.bang.guard;

import com.campus.bang.common.BizException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 内存滑动窗口限流（默认实现）。
 *
 * 为什么默认用它：限流要的是「最近 N 秒有几次」，写库会把每一次请求变成一次写操作，
 * 攻击时先被打垮的是数据库。代价是重启清零、多实例不共享 ——
 * **单实例部署可以接受，多实例部署必须切到 {@link DbRateLimiter}。**
 */
@Component
@ConditionalOnProperty(name = "campus.rate-limit.backend", havingValue = "memory", matchIfMissing = true)
public class MemoryRateLimiter implements RateLimiter {

    /** key → 最近若干次请求的时间戳（毫秒），按时间升序 */
    private final Map<String, Deque<Long>> buckets = new ConcurrentHashMap<>();

    @Override
    public void check(String key, int max, long windowSeconds) {
        long now = System.currentTimeMillis();
        long from = now - windowSeconds * 1000L;
        Deque<Long> hits = buckets.computeIfAbsent(key, k -> new ArrayDeque<>());

        long waitSeconds;
        synchronized (hits) {
            while (!hits.isEmpty() && hits.peekFirst() < from) {
                hits.pollFirst();
            }
            if (hits.size() >= max) {
                Long oldest = hits.peekFirst();
                long waitMs = oldest == null ? windowSeconds * 1000L : oldest + windowSeconds * 1000L - now;
                waitSeconds = Math.max(1, (waitMs + 999) / 1000);
            } else {
                hits.addLast(now);
                sweepIfTooMany(now);
                return;
            }
        }
        throw BizException.of(3002, "操作太频繁了，" + waitSeconds + " 秒后再试");
    }

    /** 键太多时清一遍过期的，避免长时间运行后内存只增不减 */
    private void sweepIfTooMany(long now) {
        if (buckets.size() <= 5000) {
            return;
        }
        buckets.entrySet().removeIf(e -> {
            Deque<Long> dq = e.getValue();
            synchronized (dq) {
                return dq.isEmpty() || now - dq.peekLast() > 10 * 60 * 1000L;
            }
        });
    }

    /** 便于单测：当前窗口内该 key 的计数 */
    int countFor(String key) {
        Deque<Long> dq = buckets.get(key);
        if (dq == null) {
            return 0;
        }
        synchronized (dq) {
            return dq.size();
        }
    }

    void clear() {
        buckets.clear();
    }
}

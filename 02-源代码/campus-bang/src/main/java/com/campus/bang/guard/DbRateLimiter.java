package com.campus.bang.guard;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.bang.common.BizException;
import com.campus.bang.guard.mapper.RateLimitHitMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;

/**
 * DB 限流（多实例部署用）。
 *
 * 固定窗口 + 一条原子 upsert：`insert ... on conflict do update ... returning hit_count`。
 * 两个实例同时打同一个 key 也不会丢计数，这是内存实现做不到的。
 *
 * 代价：每次 check 一次数据库写。所以只在多实例时开，单实例默认走 {@link MemoryRateLimiter}。
 * 窗口边界有「跨窗口瞬时双倍」的经典问题 —— 校园规模下可以接受，换成滑动窗口要存每次请求，
 * 那才是真正的写放大。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "campus.rate-limit.backend", havingValue = "db")
public class DbRateLimiter implements RateLimiter {

    private final RateLimitHitMapper mapper;

    @Override
    public void check(String key, int max, long windowSeconds) {
        long now = System.currentTimeMillis() / 1000;
        long window = now / windowSeconds;
        Integer hit = mapper.bump(key, window);
        int count = hit == null ? 1 : hit;

        if (count > max) {
            long remain = windowSeconds - (now % windowSeconds);
            throw BizException.of(3002, "操作太频繁了，" + Math.max(1, remain) + " 秒后再试");
        }

        // 偶尔清一下旧窗口，避免表只增不减（1/200 的概率，不额外增加定时任务）
        if (ThreadLocalRandom.current().nextInt(200) == 0) {
            try {
                mapper.delete(Wrappers.<RateLimitHit>lambdaQuery()
                        .lt(RateLimitHit::getWindowStart, window - 2));
            } catch (Exception e) {
                log.debug("限流窗口清理失败，忽略：{}", e.getClass().getName());
            }
        }
    }
}

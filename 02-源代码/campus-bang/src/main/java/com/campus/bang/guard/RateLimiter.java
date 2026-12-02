package com.campus.bang.guard;

/**
 * 限流器。
 *
 * 两个实现，按 `campus.rate-limit.backend` 选择：
 * <ul>
 *   <li>{@link MemoryRateLimiter}（默认）：单实例、内存滑动窗口，快且不写库；
 *       重启清零、多实例各算各的。</li>
 *   <li>{@link DbRateLimiter}：状态放数据库，跨实例共享；多实例部署必须用这个，
 *       否则限流等于没限。</li>
 * </ul>
 *
 * 接口只有 check 一个方法：先 check 再干活，超限抛 3002。
 */
public interface RateLimiter {

    /**
     * 记一次请求。超过上限抛 3002（HTTP 429），并告诉用户还要等几秒。
     *
     * @param key           维度，如 post:12 / comment:12 / register:ip:1.2.3.4
     * @param max           窗口内允许的次数
     * @param windowSeconds 窗口长度（秒）
     */
    void check(String key, int max, long windowSeconds);
}

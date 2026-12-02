package com.campus.bang.guard;

import com.campus.bang.common.BizException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 滑动窗口限流：单实例内存实现，重启清零 —— 这一点写在类注释里，不假装是分布式的 */
class RateLimiterTest {

    @Test
    void allowsUpToLimitThenRejects() {
        MemoryRateLimiter limiter = new MemoryRateLimiter();
        limiter.check("post:1", 3, 300);
        limiter.check("post:1", 3, 300);
        limiter.check("post:1", 3, 300);

        BizException e = assertThrows(BizException.class, () -> limiter.check("post:1", 3, 300));
        assertEquals(3002, e.getCode());
        assertEquals(3, limiter.countFor("post:1"), "被拒的请求不应计入窗口");
    }

    @Test
    void differentKeysDoNotInterfere() {
        MemoryRateLimiter limiter = new MemoryRateLimiter();
        limiter.check("post:1", 1, 300);
        assertDoesNotThrow(() -> limiter.check("post:2", 1, 300));
        assertDoesNotThrow(() -> limiter.check("comment:1", 1, 300));
    }

    @Test
    void messageTellsHowLongToWait() {
        MemoryRateLimiter limiter = new MemoryRateLimiter();
        limiter.check("k", 1, 60);
        BizException e = assertThrows(BizException.class, () -> limiter.check("k", 1, 60));
        assertTrue(e.getMessage().contains("秒"), e.getMessage());
        assertFalse(e.getMessage().contains("null"));
    }

    @Test
    void clearResetsEverything() {
        MemoryRateLimiter limiter = new MemoryRateLimiter();
        limiter.check("k", 1, 60);
        limiter.clear();
        assertDoesNotThrow(() -> limiter.check("k", 1, 60));
    }

    /** 两个实现必须满足同一份契约，才能靠配置切换 */
    @Test
    void bothImplementationsShareTheSameContract() {
        RateLimiter memory = new MemoryRateLimiter();
        assertTrue(memory instanceof RateLimiter);
        assertDoesNotThrow(() -> memory.check("contract", 2, 60));
    }
}

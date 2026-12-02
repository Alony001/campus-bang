package com.campus.bang.guard;

import com.campus.bang.common.BizException;
import com.campus.bang.guard.mapper.RateLimitHitMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * DB 限流的契约与内存版一致：窗口内前 max 次放行，第 max+1 次抛 3002。
 * 差别只在于状态存在数据库里，多实例共享。
 */
class DbRateLimiterTest {

    private final RateLimitHitMapper mapper = mock(RateLimitHitMapper.class);
    private final DbRateLimiter limiter = new DbRateLimiter(mapper);

    @Test
    void allowsUpToLimit() {
        when(mapper.bump(anyString(), anyLong())).thenReturn(1, 2, 3);
        assertDoesNotThrow(() -> limiter.check("post:1", 3, 300));
        assertDoesNotThrow(() -> limiter.check("post:1", 3, 300));
        assertDoesNotThrow(() -> limiter.check("post:1", 3, 300));
    }

    @Test
    void rejectsTheOneOverTheLimit() {
        when(mapper.bump(anyString(), anyLong())).thenReturn(4);
        BizException e = assertThrows(BizException.class, () -> limiter.check("post:1", 3, 300));
        assertEquals(3002, e.getCode());
        assertTrue(e.getMessage().contains("秒"));
    }

    @Test
    void nullCountIsTreatedAsFirstHit() {
        // returning 子句在某些驱动下可能拿不到值，保守当成第 1 次，不误杀
        when(mapper.bump(anyString(), anyLong())).thenReturn(null);
        assertDoesNotThrow(() -> limiter.check("k", 1, 60));
    }
}

package com.campus.bang.tool;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/** 倒计时是服务端算的：客户端时钟不准时，「还剩 3 小时」这种结论不能由浏览器给 */
class DeadlineServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 12, 0);

    private static Deadline deadline(LocalDateTime due, short done) {
        Deadline d = new Deadline();
        d.setDueAt(due);
        d.setDone(done);
        return d;
    }

    @Test
    void futureDeadlineCountsDownInHours() {
        Deadline d = deadline(NOW.plusHours(5), (short) 0);
        DeadlineService.fill(d, NOW);
        assertEquals(5L, d.getRemainHours());
        assertFalse(d.getOverdue());
    }

    @Test
    void pastDeadlineIsOverdueWithNegativeHours() {
        Deadline d = deadline(NOW.minusHours(3), (short) 0);
        DeadlineService.fill(d, NOW);
        assertEquals(-3L, d.getRemainHours());
        assertTrue(d.getOverdue());
    }

    @Test
    void finishedItemIsNeverMarkedOverdue() {
        // 已完成的历史清单不能一片红，否则用户会以为自己天天欠作业
        Deadline d = deadline(NOW.minusDays(2), (short) 1);
        DeadlineService.fill(d, NOW);
        assertFalse(d.getOverdue());
    }

    @Test
    void missingDueDateDoesNotCrash() {
        Deadline d = deadline(null, (short) 0);
        DeadlineService.fill(d, NOW);
        assertNull(d.getRemainHours());
        assertFalse(d.getOverdue());
    }

    @Test
    void exactlyNowIsNotYetOverdueByHourTruncation() {
        Deadline d = deadline(NOW, (short) 0);
        DeadlineService.fill(d, NOW);
        assertEquals(0L, d.getRemainHours());
        assertFalse(d.getOverdue());
    }
}

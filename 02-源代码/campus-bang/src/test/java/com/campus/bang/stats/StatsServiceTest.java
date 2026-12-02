package com.campus.bang.stats;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 看板的算法口径。这几个数一旦算错，管理员的判断就全错，
 * 所以把「环比」「区间夹取」「信用结论」单独拎出来测。
 */
class StatsServiceTest {

    @Test
    void deltaIsNullWhenYesterdayHadNothing() {
        // 昨天 0 条、今天 5 条时不能显示「+∞%」，宁可不显示
        assertNull(StatsService.deltaForTest(5, 0));
        assertEquals(0.0, StatsService.deltaForTest(0, 0));
    }

    @Test
    void deltaRoundsToTwoDecimals() {
        assertEquals(0.5, StatsService.deltaForTest(15, 10));
        assertEquals(-0.5, StatsService.deltaForTest(5, 10));
        assertEquals(0.33, StatsService.deltaForTest(4, 3));
    }

    @Test
    void rangeIsClampedToSevenThroughThirty() {
        assertEquals(7, StatsService.clampRange(1));
        assertEquals(7, StatsService.clampRange(-5));
        assertEquals(30, StatsService.clampRange(365));
        assertEquals(14, StatsService.clampRange(14));
    }

    @Test
    void creditLabelLeadsWithPenaltyWhenReported() {
        String label = StatsService.creditLabel(10, 2.0, 1);
        assertTrue(label.contains("举报"));
        assertTrue(label.contains("1"));
    }

    @Test
    void creditLabelExplainsEmptyStateInsteadOfShowingZero() {
        assertTrue(StatsService.creditLabel(0, 0, 0).contains("还没有办结"));
    }

    @Test
    void creditLabelPraisesFastResponse() {
        assertTrue(StatsService.creditLabel(3, 2.5, 0).contains("响应很快"));
        assertTrue(StatsService.creditLabel(3, 30, 0).contains("可以写得更具体"));
    }

    @Test
    void cacheTtlIsFiveMinutes() {
        assertEquals(300, StatsService.cacheTtl().toSeconds());
    }
}

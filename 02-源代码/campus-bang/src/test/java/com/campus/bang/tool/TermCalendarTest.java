package com.campus.bang.tool;

import com.campus.bang.tool.vo.CalendarVo;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** 校历：开学前、学期中、学期结束三种边界都要有明确结论，不能出现「第 0 周」或「第 47 周」 */
class TermCalendarTest {

    private final TermCalendar calendar = new TermCalendar("2026-09-01", 20);

    @Test
    void firstDayOfTermIsWeekOne() {
        assertEquals(1, calendar.weekOf(LocalDate.of(2026, 9, 1)));
        assertEquals(1, calendar.weekOf(LocalDate.of(2026, 9, 7)));
        assertEquals(2, calendar.weekOf(LocalDate.of(2026, 9, 8)));
    }

    @Test
    void beforeTermStartsReturnsZeroAndNotInTerm() {
        CalendarVo vo = calendar.at(LocalDate.of(2026, 8, 20));
        assertEquals(0, vo.getCurrentWeek());
        assertFalse(vo.getInTerm());
    }

    @Test
    void afterTermEndsClampsToTotalWeeks() {
        // 不封顶的话这里会算成第 30 周，课表页会显示得莫名其妙
        assertEquals(20, calendar.weekOf(LocalDate.of(2027, 3, 1)));
        assertFalse(calendar.at(LocalDate.of(2027, 3, 1)).getInTerm());
    }

    @Test
    void parityAlternatesByWeek() {
        assertEquals("odd", calendar.at(LocalDate.of(2026, 9, 1)).getParity());
        assertEquals("even", calendar.at(LocalDate.of(2026, 9, 8)).getParity());
    }

    @Test
    void weekdayUsesIsoNumbering() {
        // 2026-12-01 是周二
        assertEquals(2, calendar.at(LocalDate.of(2026, 12, 1)).getWeekday());
    }

    @Test
    void invalidTotalWeeksFallsBackInsteadOfBreaking() {
        assertEquals(20, new TermCalendar("2026-09-01", 0).totalWeeks());
    }
}

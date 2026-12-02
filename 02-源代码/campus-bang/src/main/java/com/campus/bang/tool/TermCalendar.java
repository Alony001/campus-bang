package com.campus.bang.tool;

import com.campus.bang.tool.vo.CalendarVo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * 校历：内置常量，不接外部系统。
 *
 * 开学日期与总周数放配置（campus.term-start / campus.term-weeks），
 * 换学期只改配置不改代码。当前教学周由服务端算，前端不自己推 ——
 * 用户机器时间不准时，「第 13 周」这种结论必须由服务端给。
 */
@Component
public class TermCalendar {

    private final LocalDate termStart;
    private final int totalWeeks;

    public TermCalendar(@Value("${campus.term-start:2026-09-01}") String termStart,
                        @Value("${campus.term-weeks:20}") int totalWeeks) {
        this.termStart = LocalDate.parse(termStart);
        this.totalWeeks = totalWeeks < 1 ? 20 : totalWeeks;
    }

    /** 今天 */
    public CalendarVo today() {
        return at(LocalDate.now());
    }

    /** 指定日期所在的校历信息 */
    public CalendarVo at(LocalDate date) {
        CalendarVo vo = new CalendarVo();
        vo.setTermStart(termStart);
        vo.setTotalWeeks(totalWeeks);
        vo.setToday(date);
        vo.setWeekday(date.getDayOfWeek().getValue());

        int raw = rawWeek(date);
        int week = Math.min(raw, totalWeeks);
        vo.setCurrentWeek(week);
        // inTerm 用未夹取的周数判断：学期结束后 currentWeek 会停在总周数，
        // 但「还在学期内」必须是 false，否则页面上会一直显示「第 20 周」
        vo.setInTerm(raw >= 1 && raw <= totalWeeks);
        vo.setParity(week % 2 == 1 ? "odd" : "even");
        return vo;
    }

    /**
     * 第几教学周。开学前返回 0；学期结束后返回总周数（不无限增长，
     * 否则「第 47 周」这种数字会让课表页显示得莫名其妙）。
     */
    public int weekOf(LocalDate date) {
        return Math.min(rawWeek(date), totalWeeks);
    }

    /** 未夹取的周数，只给 inTerm 判断用 */
    private int rawWeek(LocalDate date) {
        if (date.isBefore(termStart)) {
            return 0;
        }
        long days = ChronoUnit.DAYS.between(termStart, date);
        return (int) (days / 7 + 1);
    }

    public int totalWeeks() {
        return totalWeeks;
    }

    public LocalDate termStart() {
        return termStart;
    }
}

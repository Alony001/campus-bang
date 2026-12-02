package com.campus.bang.tool.vo;

import com.campus.bang.tool.Timetable;
import lombok.Data;

import java.util.List;

/** 一周视图：把「第 N 周」和该周有效的课一起返回，前端不用自己算单双周 */
@Data
public class TimetableWeekVo {

    private Integer week;
    private Integer currentWeek;
    private Integer totalWeeks;

    /** 该周有效的课，已按 星期、开始节 排好 */
    private List<Timetable> list;
}

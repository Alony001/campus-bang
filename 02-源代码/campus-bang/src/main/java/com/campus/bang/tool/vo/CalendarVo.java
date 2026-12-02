package com.campus.bang.tool.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDate;

/** 校历：内置常量 + 当前教学周，不接外部系统 */
@Data
public class CalendarVo {

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate termStart;

    /** 总周数 */
    private Integer totalWeeks;

    /** 当前教学周；开学前为 0，超过总周数后按总周数封顶 */
    private Integer currentWeek;

    /** 0 表示不在学期内 */
    private Boolean inTerm;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate today;

    /** 1 周一 … 7 周日 */
    private Integer weekday;

    /** odd / even，本周是单周还是双周 */
    private String parity;
}

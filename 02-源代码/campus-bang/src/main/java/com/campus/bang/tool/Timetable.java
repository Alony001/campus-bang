package com.campus.bang.tool;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 课表条目。一格课一行，换周次的课拆成多行。
 * 不存任何教务凭据 —— 这张表只装「解析后的结果」。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_timetable")
public class Timetable extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String courseName;
    private String teacher;
    private String location;

    /** 1 周一 … 7 周日 */
    private Short weekday;

    /** 第几节开始 / 结束，1—12 */
    private Short startSection;
    private Short endSection;

    /** 周次区间与单双周 */
    private Short weekStart;
    private Short weekEnd;

    /** 0 每周 1 单周 2 双周 */
    private Short weekType;

    /** 0—7 配色索引 */
    private Short color;

    /** 1 手动录入 2 CSV 导入 */
    private Short source;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;
}

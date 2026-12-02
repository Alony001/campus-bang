package com.campus.bang.tool.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 课表条目入参。跨字段关系（结束节 >= 开始节等）在 Service 里校验。 */
@Data
public class TimetableBo {

    @NotBlank(message = "课程名不能空")
    @Size(max = 64, message = "课程名最多 64 字")
    private String courseName;

    @Size(max = 32, message = "老师最多 32 字")
    private String teacher;

    @Size(max = 64, message = "地点最多 64 字")
    private String location;

    @NotNull(message = "星期几不能空")
    @Min(value = 1, message = "星期只能是 1—7")
    @Max(value = 7, message = "星期只能是 1—7")
    private Short weekday;

    @NotNull(message = "开始节不能空")
    @Min(value = 1, message = "节次只能是 1—12")
    @Max(value = 12, message = "节次只能是 1—12")
    private Short startSection;

    @NotNull(message = "结束节不能空")
    @Min(value = 1, message = "节次只能是 1—12")
    @Max(value = 12, message = "节次只能是 1—12")
    private Short endSection;

    @Min(value = 1, message = "起始周最小 1")
    @Max(value = 30, message = "起始周最大 30")
    private Short weekStart;

    @Min(value = 1, message = "结束周最小 1")
    @Max(value = 30, message = "结束周最大 30")
    private Short weekEnd;

    /** 0 每周 1 单周 2 双周 */
    @Min(value = 0, message = "周次类型只能是 0/1/2")
    @Max(value = 2, message = "周次类型只能是 0/1/2")
    private Short weekType;

    @Min(value = 0, message = "配色索引 0—7")
    @Max(value = 7, message = "配色索引 0—7")
    private Short color;
}

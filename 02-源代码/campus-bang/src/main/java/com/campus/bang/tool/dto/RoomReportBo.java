package com.campus.bang.tool.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/** 空教室上报入参 */
@Data
public class RoomReportBo {

    @NotBlank(message = "写一下是哪栋楼")
    @Size(max = 32, message = "楼名最多 32 字")
    private String building;

    @NotBlank(message = "写一下教室号")
    @Size(max = 16, message = "教室号最多 16 字")
    private String roomNo;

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

    /** 0 空闲 1 占用 */
    @NotNull(message = "选一下是空着还是有人")
    @Min(value = 0, message = "只能上报空闲或占用")
    @Max(value = 1, message = "只能上报空闲或占用")
    private Short busy;

    /** 为空则按今天算 */
    private LocalDate reportDate;
}

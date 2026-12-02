package com.campus.bang.tool.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/** 作业与 DDL 提醒入参 */
@Data
public class DeadlineBo {

    @NotBlank(message = "写清楚要交什么")
    @Size(max = 100, message = "标题最多 100 字")
    private String title;

    @Size(max = 64, message = "课程名最多 64 字")
    private String courseName;

    @NotNull(message = "截止时间不能空")
    private LocalDateTime dueAt;

    private LocalDateTime remindAt;

    @Min(value = 0, message = "完成状态只能是 0 或 1")
    private Short done;

    private Long refPostId;
}

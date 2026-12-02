package com.campus.bang.report.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 申诉入参。理由必填，且给个长度下限 —— 「我不服」这种没法复核 */
@Data
public class AppealBo {

    @NotBlank(message = "写一下为什么觉得处理错了")
    @Size(min = 10, max = 500, message = "申诉理由 10—500 字")
    private String reason;
}

package com.campus.bang.report.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 申诉复核入参。decision：1 维持原处置，2 撤销原处置 */
@Data
public class ReviewBo {

    @NotNull(message = "选一个复核结论")
    @Min(value = 1, message = "结论只能是 1 维持 或 2 撤销")
    @Max(value = 2, message = "结论只能是 1 维持 或 2 撤销")
    private Short decision;

    @NotBlank(message = "复核意见必须写")
    @Size(max = 200, message = "复核意见最多 200 字")
    private String note;
}

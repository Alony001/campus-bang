package com.campus.bang.report.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 举报入参 */
@Data
public class ReportBo {

    @NotBlank(message = "举报对象类型不能空")
    @Pattern(regexp = "^(post|comment|user)$", message = "只能举报帖子、评论或用户")
    private String targetType;

    @NotNull(message = "举报对象不能空")
    private Long targetId;

    @NotBlank(message = "选一个举报理由")
    @Pattern(regexp = "^(spam|fraud|abuse|porn|illegal|other)$", message = "举报理由不在可选范围内")
    private String reasonCode;

    @Size(max = 500, message = "补充说明最多 500 字")
    private String detail;
}

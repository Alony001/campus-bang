package com.campus.bang.report.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 审核处置入参。action：0 无 1 删除内容 2 封禁用户 3 删除并封禁 */
@Data
public class HandleBo {

    @NotNull(message = "选一个处置方式")
    @Min(value = 0, message = "处置方式只能是 0—3")
    @Max(value = 3, message = "处置方式只能是 0—3")
    private Short action;

    @Size(max = 200, message = "处置说明最多 200 字")
    private String note;
}

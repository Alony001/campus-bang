package com.campus.bang.tool.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/**
 * 教务同步准入开关的修改入参。
 * 只有管理员能改，每次修改都写操作日志 —— 谁改的、从什么改成什么、依据什么。
 */
@Data
public class PolicyBo {

    @NotBlank(message = "学校名不能空")
    @Size(max = 64, message = "学校名最多 64 字")
    private String schoolName;

    @Min(value = 0, message = "只有 L0 与 L1 两档")
    @Max(value = 1, message = "只有 L0 与 L1 两档")
    private Short level;

    @Size(max = 64, message = "授权方最多 64 字")
    private String grantParty;

    private LocalDate grantedAt;

    @Size(max = 255, message = "凭据位置说明最多 255 字")
    private String credentialRef;

    @Size(max = 64, message = "适配器标识最多 64 字")
    private String adapterCode;

    @Size(max = 200, message = "备注最多 200 字")
    private String remark;
}

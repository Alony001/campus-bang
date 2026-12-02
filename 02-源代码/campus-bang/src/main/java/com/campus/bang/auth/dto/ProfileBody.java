package com.campus.bang.auth.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 个人资料维护。只允许改这些字段：
 * 账号、角色、认证状态、密码都不在可改范围内。
 */
@Data
public class ProfileBody {

    @NotBlank(message = "昵称不能为空")
    @Size(max = 30, message = "昵称最多 30 个字")
    private String nickName;

    @Size(max = 255, message = "头像地址最多 255 字")
    private String avatar;

    @Size(max = 64, message = "院系最多 64 字")
    private String campusDept;

    @Min(value = 1900, message = "年级不对")
    @Max(value = 2100, message = "年级不对")
    private Short grade;

    @Size(max = 200, message = "简介最多 200 字")
    private String bio;

    /** 智能辅助开关：1 开 0 关，不传则保持原值 */
    private Short smartAssist;
}

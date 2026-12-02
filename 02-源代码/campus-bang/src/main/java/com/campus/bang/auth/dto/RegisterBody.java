package com.campus.bang.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RegisterBody {

    @NotBlank(message = "请输入账号")
    @Size(min = 4, max = 30, message = "账号长度 4-30 位")
    private String userName;

    @NotBlank(message = "请输入昵称")
    @Size(max = 30, message = "昵称最多 30 个字")
    private String nickName;

    @NotBlank(message = "请输入密码")
    @Size(min = 6, max = 32, message = "密码长度 6-32 位")
    private String password;

    @Email(message = "邮箱格式不对")
    @Size(max = 128, message = "邮箱最多 128 字")
    private String email;

    @Size(max = 64, message = "院系最多 64 字")
    private String campusDept;

    private Short grade;
}

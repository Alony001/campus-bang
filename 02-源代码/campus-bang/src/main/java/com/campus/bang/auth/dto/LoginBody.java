package com.campus.bang.auth.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class LoginBody {

    @NotBlank(message = "请输入账号")
    private String userName;

    @NotBlank(message = "请输入密码")
    private String password;
}

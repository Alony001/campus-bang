package com.campus.bang.auth.vo;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class LoginVo {

    private String token;
    private Long userId;
    private String userName;
    private String nickName;
    private Short role;
    private Short authStatus;
}

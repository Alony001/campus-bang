package com.campus.bang.guard;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 登录失败计数。fail_key 形如 u:20220101 或 ip:127.0.0.1。
 * 只记计数与锁定截止时间 —— 不记密码、不记原始请求体。
 * 锁定期过了解锁并清零；永久封禁是管理员的事（sys_user.status），不是这张表。
 */
@Data
@TableName("sys_login_fail")
public class LoginFail {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String failKey;
    private Short failCount;
    private LocalDateTime lockedUntil;
    private LocalDateTime lastFailAt;
}

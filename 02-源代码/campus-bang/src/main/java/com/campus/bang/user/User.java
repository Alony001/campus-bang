package com.campus.bang.user;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user")
public class User extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String userName;
    private String nickName;
    private String email;

    /** BCrypt 哈希，任何情况下都不返回给前端 */
    @JsonIgnore
    private String password;

    private String campusDept;
    private Short grade;

    /** 0 游客 1 待验证 2 已认证 */
    private Short authStatus;

    /** 智能辅助开关：1 开 0 关 */
    private Short smartAssist;

    /** 0 学生 1 管理员 */
    private Short role;

    /** 1 正常 0 封禁 */
    private Short status;

    private String avatar;
    private String bio;
    private LocalDateTime lastLoginAt;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;
}

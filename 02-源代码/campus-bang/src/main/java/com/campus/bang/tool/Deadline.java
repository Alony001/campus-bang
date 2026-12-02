package com.campus.bang.tool;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 作业与 DDL 提醒。倒计时在服务端算好，前端只显示 ——
 * 客户端时钟不准的时候，「还剩 3 小时」这种数字必须是服务端给的。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_deadline")
public class Deadline extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;
    private String courseName;
    private String title;
    private LocalDateTime dueAt;
    private LocalDateTime remindAt;

    /** 0 未完成 1 已完成 */
    private Short done;

    private Long refPostId;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;

    /** 非数据库字段：距截止还有多少小时，负数表示已过期 */
    @TableField(exist = false)
    private Long remainHours;

    /** 非数据库字段：是否已过截止时间且未完成 */
    @TableField(exist = false)
    private Boolean overdue;
}

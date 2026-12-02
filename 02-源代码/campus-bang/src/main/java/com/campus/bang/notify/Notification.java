package com.campus.bang.notify;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 站内通知。只做「有事找你」三类：有人回复你、你的举报有结果、你的组队有人报名。
 * 不做推送、不做订阅、不发邮件 —— 通知多了就是骚扰。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_notification")
public class Notification extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** reply 回复 / comment 评论 / report 举报结果 / join 报名 / system 系统 */
    private String type;

    private String title;
    private String body;

    /** post / comment / report / conversation */
    private String refType;
    private Long refId;

    /** 0 未读 1 已读 */
    private Short isRead;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;
}

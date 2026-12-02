package com.campus.bang.report;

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
 * 举报。目标是帖子、评论或用户三者之一。
 * 处置留痕三件套：handled_by / handled_at / action_taken，缺一不可 ——
 * 「谁删的、依据什么」查不出来，治理就等于没做。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_report")
public class Report extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** post / comment / user */
    private String targetType;
    private Long targetId;

    /** 被举报内容的作者。举报时写入 —— 内容被软删除后就查不到人了，申诉要靠它 */
    private Long targetOwnerId;

    /** spam 广告 fraud 诈骗 abuse 辱骂 porn 色情 illegal 违法 other 其它 */
    private String reasonCode;
    private String detail;

    private Long reporterId;

    /** 0 待处理 1 已处理 2 已驳回 */
    private Short status;

    /** 0 无 1 删除内容 2 封禁用户 3 删除并封禁 */
    private Short actionTaken;

    private Long handledBy;
    private LocalDateTime handledAt;
    private String handleNote;

    /** 1 已公示；只公示「判了什么」，不公示举报人与被处置人 */
    private Short published;
    private LocalDateTime publishedAt;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;

    /** 非数据库字段：被举报对象的标题/摘要，审核队列要能直接看懂举报的是哪一条 */
    @TableField(exist = false)
    private String targetTitle;

    /** 非数据库字段：举报人昵称 */
    @TableField(exist = false)
    private String reporterNick;

    /** 非数据库字段：1 一般违规 2 涉嫌违法，由 reason_code 推出 */
    @TableField(exist = false)
    private Short severity;
}

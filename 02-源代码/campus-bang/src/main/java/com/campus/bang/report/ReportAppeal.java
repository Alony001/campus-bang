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
 * 举报申诉。被处置的人有一次申辩机会，换一名管理员复核 —— 防单人误判。
 * 一人一案只能申诉一次（唯一键兜底），避免反复申诉把队列刷爆。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_report_appeal")
public class ReportAppeal extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long reportId;
    private Long appellantId;

    /** 申诉理由，必填 —— 只说「我不服」的申诉没法复核 */
    private String reason;

    /** 0 待复核 1 维持原处置 2 撤销原处置 */
    private Short status;

    private Long reviewerId;
    private LocalDateTime reviewedAt;
    private String reviewNote;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;

    /** 非数据库字段：给管理端队列看的上下文 */
    @TableField(exist = false)
    private String appellantNick;
    @TableField(exist = false)
    private String reportReason;
    @TableField(exist = false)
    private Short reportAction;
    @TableField(exist = false)
    private Long reportHandledBy;
    @TableField(exist = false)
    private String targetTitle;
}

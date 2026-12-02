package com.campus.bang.report.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 我受到的处置。工作台用它告诉用户「你被处理过什么、能不能申诉」。
 * 不给前端看举报人是谁 —— 那会变成报复指南。
 */
@Data
public class PenaltyVo {

    private Long reportId;
    private String reasonCode;
    private String reasonLabel;

    /** 1 删除内容 2 封禁 3 删除并封禁 */
    private Short actionTaken;
    private String actionLabel;

    private String targetType;
    private String targetTitle;
    private LocalDateTime handledAt;
    private String handleNote;

    /** 申诉状态：null 未申诉，0 待复核，1 维持，2 已撤销 */
    private Short appealStatus;
    private Long appealId;
}

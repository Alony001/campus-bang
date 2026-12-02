package com.campus.bang.report.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 处置公示条目。
 *
 * 只公示「判了什么、为什么判、什么时候判的」——
 * **不公示举报人，也不公示被处置人**。公示的目的是让规则可预期，
 * 不是把人挂出来示众；后者会让人不敢举报，也让人不敢说话。
 */
@Data
public class PublicReportVo {

    private Long id;

    /** 举报理由的中文名 */
    private String reasonLabel;

    /** 处置方式的中文名 */
    private String actionLabel;

    /** post / comment / user */
    private String targetType;
    private String targetTypeLabel;

    /** 处置说明，管理员写的那句话 */
    private String note;

    private LocalDateTime publishedAt;
}

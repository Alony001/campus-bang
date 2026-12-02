package com.campus.bang.tool;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 教务同步准入开关。
 *
 * ⚠ 合规相关：本表只承载「开关 + 授权留痕」，交付包内没有任何爬虫实现类。
 * 默认 L0（关闭），未与学校书面谈定前不显示同步入口。
 * 判断依据见《产品蓝图》D4「准入开关：谈拢才开」。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_timetable_policy")
public class TimetablePolicy extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String schoolName;

    /** 0 L0 关闭（默认）1 L1 已授权 */
    private Short level;

    /** 授权方，必须是学校或其授权部门 */
    private String grantParty;
    private LocalDate grantedAt;

    /** 凭据存放位置说明，只记位置不记凭据本身 */
    private String credentialRef;

    /** 适配器标识，交付包内无实现，仅占位 */
    private String adapterCode;

    private String remark;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;
}

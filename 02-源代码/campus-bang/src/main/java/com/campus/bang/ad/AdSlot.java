package com.campus.bang.ad;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 广告位。默认关闭：enabled 默认 0，种子数据也不插启用行。
 * 结构先留好，等单校日活稳定再决定开不开 —— 位置设计好不等于现在就要赚钱。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_ad_slot")
public class AdSlot extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** feed 信息流 / detail 详情底 / sidebar 右栏 / mobile 移动底条 / search 搜索顶 */
    private String position;

    private String title;
    private String subtitle;
    private String imageUrl;
    private String linkUrl;

    private String advertiser;

    /** 品类，命中黑名单直接拒绝保存 */
    private String category;

    /** 1 启用 0 关闭 */
    private Short enabled;

    private Short weight;

    private LocalDateTime startAt;
    private LocalDateTime endAt;

    private Integer impressionCount;
    private Integer clickCount;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;
}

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
 * 空教室众包上报。一人一格一天一票（唯一键保证），
 * 聚合时取最近 7 天按多数票定状态 —— 数据来源是学生看到的，不是教务系统给的，
 * 所以产品上叫「众包」，不叫「实时空教室」。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_room_report")
public class RoomReport extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String building;
    private String roomNo;
    private Short weekday;
    private Short startSection;
    private Short endSection;

    /** 0 空闲 1 占用 */
    private Short busy;

    /** 上报的是哪一天的情况，不是提交时间 */
    private LocalDate reportDate;

    private Long reporterId;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;
}

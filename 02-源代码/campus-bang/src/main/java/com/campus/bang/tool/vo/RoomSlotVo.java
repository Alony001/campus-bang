package com.campus.bang.tool.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDate;

/** 空教室聚合结果。status 由 Service 按票数算出，不放进 SQL 里判断。 */
@Data
public class RoomSlotVo {

    private String building;
    private String roomNo;
    private Short startSection;
    private Short endSection;

    private Integer idleVotes;
    private Integer busyVotes;
    private Integer totalVotes;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate lastDate;

    /** 我最近一次投的票：0 空闲 1 占用，null 表示我没报过 */
    private Short myVote;

    /** 0 空闲 1 占用，由票数多数决定 */
    private Short status;

    /** 置信度：票数越多越可信，界面上用它决定要不要显示「1 人说」 */
    private String confidence;
}

package com.campus.bang.stats;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 日粒度统计快照。
 *
 * 不继承 BaseEntity：它是计算结果，不是人操作的对象，没有「谁改的」这个概念。
 * 当天数据不写快照，由接口实时补算 —— 否则「今天的趋势」永远是 0。
 */
@Data
@TableName("stat_daily")
public class StatDaily {

    @TableId(type = IdType.INPUT)
    private LocalDate statDate;

    private Integer postCount;
    private Integer doneCount;
    private Integer commentCount;
    private Integer newUserCount;
    private Integer activeUserCount;
    private Integer convCount;
    private Integer msgCount;
    private LocalDateTime computedAt;
}

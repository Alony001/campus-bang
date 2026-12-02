package com.campus.bang.tool.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campus.bang.tool.RoomReport;
import com.campus.bang.tool.vo.RoomSlotVo;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface RoomReportMapper extends BaseMapper<RoomReport> {

    /**
     * 按「楼 + 教室 + 星期 + 节次」聚合最近 7 天的上报，按多数票定状态。
     *
     * 三个细节：
     * 1. 只取 report_date >= 今天-6 的记录，上周的空闲信息不能用来判断今天；
     * 2. my_vote 取我最近一次投票，用来在界面上标出「我报的是空闲」；
     *    array_agg 里带上 order by report_date desc，再剥掉 null 取第一个；
     * 3. 不返回「没有上报」的教室 —— 那是不知道，不是空闲。
     */
    @Select("""
            <script>
            select building,
                   room_no           as "roomNo",
                   start_section     as "startSection",
                   end_section       as "endSection",
                   sum(case when busy = 0 then 1 else 0 end) as "idleVotes",
                   sum(case when busy = 1 then 1 else 0 end) as "busyVotes",
                   count(*)          as "totalVotes",
                   max(report_date)  as "lastDate",
                   (array_remove(array_agg(case when reporter_id = #{me} then busy end
                                               order by report_date desc), null))[1] as "myVote"
              from b_room_report
             where is_deleted = 0
               and weekday = #{weekday}
               and report_date &gt;= current_date - 6
            <if test="building != null and building != ''">
               and building = #{building}
            </if>
             group by building, room_no, start_section, end_section
             order by building, room_no, start_section
            </script>
            """)
    List<RoomSlotVo> selectSlots(@Param("weekday") Short weekday,
                                 @Param("building") String building,
                                 @Param("me") Long me);
}

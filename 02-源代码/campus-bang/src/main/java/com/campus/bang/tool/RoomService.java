package com.campus.bang.tool;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.bang.common.Authz;
import com.campus.bang.common.BizException;
import com.campus.bang.tool.dto.RoomReportBo;
import com.campus.bang.tool.mapper.RoomReportMapper;
import com.campus.bang.tool.vo.RoomSlotVo;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

/**
 * 空教室众包。
 *
 * 叫「众包」不叫「实时空教室」：数据是学生看到的，不是教务系统给的。
 * 聚合规则——最近 7 天、按票数多数、一人一格一天一票（唯一键保证）。
 * 没有上报的教室不返回：那是「不知道」，不是「空闲」。
 */
@Service
@RequiredArgsConstructor
public class RoomService {

    private final RoomReportMapper roomReportMapper;

    public List<RoomSlotVo> slots(Short weekday, String building) {
        short wd = weekday == null ? (short) LocalDate.now().getDayOfWeek().getValue() : weekday;
        if (wd < 1 || wd > 7) {
            throw BizException.of(1001, "星期只能是 1—7");
        }
        List<RoomSlotVo> list = roomReportMapper.selectSlots(wd, building, Authz.uid());
        list.forEach(RoomService::decide);
        return list;
    }

    /**
     * 投票。同一个人对同一格同一天只能有一票：
     * 先 update，没更新到再 insert；并发插入撞唯一键时退回 update。
     */
    public void report(RoomReportBo bo) {
        if (bo.getEndSection() < bo.getStartSection()) {
            throw BizException.of(1001, "结束节不能早于开始节");
        }
        LocalDate date = bo.getReportDate() == null ? LocalDate.now() : bo.getReportDate();
        if (date.isAfter(LocalDate.now())) {
            throw BizException.of(1001, "不能上报还没到的日子");
        }
        if (date.isBefore(LocalDate.now().minusDays(6))) {
            throw BizException.of(1001, "只收最近 7 天的上报");
        }

        String building = bo.getBuilding().trim();
        String roomNo = bo.getRoomNo().trim();
        long uid = Authz.uid();

        int updated = roomReportMapper.update(null, Wrappers.<RoomReport>lambdaUpdate()
                .eq(RoomReport::getBuilding, building)
                .eq(RoomReport::getRoomNo, roomNo)
                .eq(RoomReport::getWeekday, bo.getWeekday())
                .eq(RoomReport::getStartSection, bo.getStartSection())
                .eq(RoomReport::getReportDate, date)
                .eq(RoomReport::getReporterId, uid)
                .set(RoomReport::getBusy, bo.getBusy())
                .set(RoomReport::getEndSection, bo.getEndSection()));
        if (updated > 0) {
            return;
        }

        RoomReport r = new RoomReport();
        r.setBuilding(building);
        r.setRoomNo(roomNo);
        r.setWeekday(bo.getWeekday());
        r.setStartSection(bo.getStartSection());
        r.setEndSection(bo.getEndSection());
        r.setBusy(bo.getBusy());
        r.setReportDate(date);
        r.setReporterId(uid);
        r.setIsDeleted((short) 0);
        try {
            roomReportMapper.insert(r);
        } catch (DuplicateKeyException e) {
            // 并发下两次 insert 都过了上面的 update，唯一键兜底；不报错，视为已投票
            roomReportMapper.update(null, Wrappers.<RoomReport>lambdaUpdate()
                    .eq(RoomReport::getBuilding, building)
                    .eq(RoomReport::getRoomNo, roomNo)
                    .eq(RoomReport::getWeekday, bo.getWeekday())
                    .eq(RoomReport::getStartSection, bo.getStartSection())
                    .eq(RoomReport::getReportDate, date)
                    .eq(RoomReport::getReporterId, uid)
                    .set(RoomReport::getBusy, bo.getBusy())
                    .set(RoomReport::getEndSection, bo.getEndSection()));
        }
    }

    /** 已出现过的楼名，给前端做输入提示 */
    public List<String> buildings() {
        return roomReportMapper.selectList(Wrappers.<RoomReport>lambdaQuery()
                        .select(RoomReport::getBuilding)
                        .groupBy(RoomReport::getBuilding)
                        .orderByAsc(RoomReport::getBuilding))
                .stream().map(RoomReport::getBuilding).distinct().toList();
    }

    /** 票数定状态，并给出可读的置信度 */
    static void decide(RoomSlotVo vo) {
        int idle = vo.getIdleVotes() == null ? 0 : vo.getIdleVotes();
        int busy = vo.getBusyVotes() == null ? 0 : vo.getBusyVotes();
        vo.setStatus((short) (busy > idle ? 1 : 0));
        int total = idle + busy;
        if (total >= 3) {
            vo.setConfidence("多数人确认");
        } else if (total == 2) {
            vo.setConfidence("两人上报");
        } else {
            vo.setConfidence("仅 1 人上报");
        }
    }
}

package com.campus.bang.tool;

import cn.dev33.satoken.stp.StpUtil;
import com.campus.bang.TableMeta;
import com.campus.bang.common.BizException;
import com.campus.bang.tool.dto.RoomReportBo;
import com.campus.bang.tool.mapper.RoomReportMapper;
import com.campus.bang.tool.vo.RoomSlotVo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;

/** 空教室靠票数定状态：2 票占用 1 票空闲就是「有人」，且要告诉用户这是几个人说的 */
class RoomServiceTest {

    @BeforeAll
    static void initMeta() {
        TableMeta.init(RoomReport.class);
    }

    private MockedStatic<StpUtil> auth;

    @BeforeEach
    void login() {
        auth = mockStatic(StpUtil.class);
        auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
    }

    @AfterEach
    void logout() {
        auth.close();
    }

    private static RoomSlotVo slot(int idle, int busy) {
        RoomSlotVo vo = new RoomSlotVo();
        vo.setIdleVotes(idle);
        vo.setBusyVotes(busy);
        return vo;
    }

    @Test
    void majorityWins() {
        RoomSlotVo vo = slot(1, 2);
        RoomService.decide(vo);
        assertEquals((short) 1, vo.getStatus());
        assertEquals("多数人确认", vo.getConfidence());
    }

    @Test
    void tieCountsAsFreeNotBusy() {
        // 票数打平时按「空着」处理：错报空教室的代价（白跑一趟）小于错报占用（错过可用教室）
        RoomSlotVo vo = slot(1, 1);
        RoomService.decide(vo);
        assertEquals((short) 0, vo.getStatus());
        assertEquals("两人上报", vo.getConfidence());
    }

    @Test
    void singleVoteIsLabelledHonestly() {
        RoomSlotVo vo = slot(0, 1);
        RoomService.decide(vo);
        assertEquals((short) 1, vo.getStatus());
        assertEquals("仅 1 人上报", vo.getConfidence());
    }

    @Test
    void rejectsFutureDates() {
        RoomService service = new RoomService(org.mockito.Mockito.mock(RoomReportMapper.class));
        RoomReportBo bo = new RoomReportBo();
        bo.setBuilding("教二");
        bo.setRoomNo("108");
        bo.setWeekday((short) 3);
        bo.setStartSection((short) 5);
        bo.setEndSection((short) 6);
        bo.setBusy((short) 1);
        bo.setReportDate(LocalDate.now().plusDays(1));

        assertEquals(1001, assertThrows(BizException.class, () -> service.report(bo)).getCode());
    }

    @Test
    void rejectsReportsOlderThanAWeek() {
        RoomService service = new RoomService(org.mockito.Mockito.mock(RoomReportMapper.class));
        RoomReportBo bo = new RoomReportBo();
        bo.setBuilding("教二");
        bo.setRoomNo("108");
        bo.setWeekday((short) 3);
        bo.setStartSection((short) 5);
        bo.setEndSection((short) 6);
        bo.setBusy((short) 0);
        bo.setReportDate(LocalDate.now().minusDays(8));

        assertEquals(1001, assertThrows(BizException.class, () -> service.report(bo)).getCode());
    }

    @Test
    void rejectsReversedSections() {
        RoomService service = new RoomService(org.mockito.Mockito.mock(RoomReportMapper.class));
        RoomReportBo bo = new RoomReportBo();
        bo.setBuilding("教二");
        bo.setRoomNo("108");
        bo.setWeekday((short) 3);
        bo.setStartSection((short) 6);
        bo.setEndSection((short) 5);
        bo.setBusy((short) 0);

        assertEquals(1001, assertThrows(BizException.class, () -> service.report(bo)).getCode());
    }
}

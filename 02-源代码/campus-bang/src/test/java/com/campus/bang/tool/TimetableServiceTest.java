package com.campus.bang.tool;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.campus.bang.TableMeta;
import com.campus.bang.common.BizException;
import com.campus.bang.tool.dto.TimetableBo;
import com.campus.bang.tool.dto.TimetableImportBo;
import com.campus.bang.tool.mapper.TimetableMapper;
import com.campus.bang.tool.mapper.TimetablePolicyMapper;
import com.campus.bang.tool.vo.ImportResultVo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.dao.DuplicateKeyException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

class TimetableServiceTest {

    @BeforeAll
    static void initMeta() {
        TableMeta.init(Timetable.class, TimetablePolicy.class);
    }

    private final TimetableMapper mapper = mock(TimetableMapper.class);
    private final TimetablePolicyMapper policyMapper = mock(TimetablePolicyMapper.class);
    private final ProviderRegistry registry = new ProviderRegistry(List.of(new MockCampusProvider(true)));
    private final TimetableService service =
            new TimetableService(mapper, policyMapper, new TermCalendar("2026-09-01", 20), registry);

    private MockedStatic<StpUtil> auth;

    @BeforeEach
    void login() {
        auth = mockStatic(StpUtil.class);
        auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
        auth.when(StpUtil::getSession).thenReturn(mock(SaSession.class));
    }

    @AfterEach
    void logout() {
        auth.close();
    }

    private static Timetable course(short start, short end, short type) {
        Timetable t = new Timetable();
        t.setWeekStart(start);
        t.setWeekEnd(end);
        t.setWeekType(type);
        return t;
    }

    @Test
    void weekFilterRespectsRangeAndParity() {
        Timetable odd = course((short) 1, (short) 16, (short) 1);
        Timetable even = course((short) 1, (short) 16, (short) 2);
        Timetable all = course((short) 1, (short) 16, (short) 0);
        Timetable late = course((short) 9, (short) 16, (short) 0);

        assertTrue(TimetableService.activeInWeek(odd, 3));
        assertFalse(TimetableService.activeInWeek(odd, 4));
        assertTrue(TimetableService.activeInWeek(even, 4));
        assertFalse(TimetableService.activeInWeek(even, 3));
        assertTrue(TimetableService.activeInWeek(all, 8));
        // 周次范围之外，不管单双周都不上
        assertFalse(TimetableService.activeInWeek(late, 8));
        assertTrue(TimetableService.activeInWeek(late, 9));
    }

    @Test
    void nullWeekFieldsAreTreatedAsFullTerm() {
        Timetable t = new Timetable();
        assertTrue(TimetableService.activeInWeek(t, 5));
        assertFalse(TimetableService.activeInWeek(t, 17));
    }

    @Test
    void rejectsReversedSectionsAndWeeks() {
        TimetableBo bo = new TimetableBo();
        bo.setStartSection((short) 5);
        bo.setEndSection((short) 3);
        assertEquals(1001, assertThrows(BizException.class,
                () -> TimetableService.validate(bo)).getCode());

        TimetableBo weeks = new TimetableBo();
        weeks.setStartSection((short) 1);
        weeks.setEndSection((short) 2);
        weeks.setWeekStart((short) 10);
        weeks.setWeekEnd((short) 3);
        assertEquals(1001, assertThrows(BizException.class,
                () -> TimetableService.validate(weeks)).getCode());
    }

    @Test
    void duplicateSlotBecomesReadableBusinessError() {
        when(mapper.insert(any(Timetable.class))).thenThrow(new DuplicateKeyException("uk_tt_user_slot"));

        TimetableBo bo = new TimetableBo();
        bo.setCourseName("数据结构");
        bo.setWeekday((short) 1);
        bo.setStartSection((short) 1);
        bo.setEndSection((short) 2);

        BizException e = assertThrows(BizException.class, () -> service.create(bo));
        assertEquals(1001, e.getCode());
        assertTrue(e.getMessage().contains("数据结构"));
    }

    @Test
    void importReplaceClearsOldRowsAndCountsOutcomes() {
        when(mapper.delete(any())).thenReturn(3);
        when(mapper.insert(any(Timetable.class)))
                .thenReturn(1)
                .thenThrow(new DuplicateKeyException("dup"))
                .thenReturn(1);

        TimetableImportBo bo = new TimetableImportBo();
        bo.setCsv("""
                数据结构,1,1,2,1-16
                数据结构,1,1,2,1-16
                坏行,星期八,1,2
                计算机网络,2,3,4,1-16
                """);
        bo.setMode("replace");

        ImportResultVo r = service.importCsv(bo);
        assertEquals(3, r.getRemoved());
        assertEquals(2, r.getInserted());
        assertEquals(1, r.getSkipped());
        assertEquals(1, r.getFailed());
        assertTrue(r.getErrors().get(0).contains("星期"));
    }

    @Test
    void importAppendDoesNotDeleteAnything() {
        when(mapper.insert(any(Timetable.class))).thenReturn(1);

        TimetableImportBo bo = new TimetableImportBo();
        bo.setCsv("数据结构,1,1,2,1-16");
        bo.setMode("append");

        ImportResultVo r = service.importCsv(bo);
        assertEquals(1, r.getInserted());
        assertEquals(0, r.getRemoved());
        verify(mapper, never()).delete(any());
    }

    @Test
    void importWithoutAnyParsableRowFailsLoudly() {
        TimetableImportBo bo = new TimetableImportBo();
        bo.setCsv("   \n  ");
        assertEquals(1001, assertThrows(BizException.class, () -> service.importCsv(bo)).getCode());
    }

    @Test
    void cannotDeleteSomebodyElsesCourse() {
        Timetable other = new Timetable();
        other.setId(9L);
        other.setUserId(99L);
        when(mapper.selectById(9L)).thenReturn(other);

        assertEquals(1003, assertThrows(BizException.class, () -> service.delete(9L)).getCode());
        verify(mapper, never()).deleteById(anyLong());
    }

    @Test
    void syncStatusIsOffWhilePolicyIsClosed() {
        when(policyMapper.selectList(any())).thenReturn(java.util.List.of());

        var status = service.syncStatus();
        assertFalse(status.isCanSync(), "L0 时即便有适配器也不给用");
        assertEquals((short) 0, status.getPolicyLevel());
        assertTrue(status.getMessage().contains("CSV"));
    }

    @Test
    void syncStatusTurnsOnOnlyWhenPolicyAndAdapterBothReady() {
        TimetablePolicy open = new TimetablePolicy();
        open.setId(1L);
        open.setSchoolName("本校");
        open.setLevel((short) 1);
        open.setAdapterCode("mock");
        when(policyMapper.selectList(any())).thenReturn(java.util.List.of(open));

        var status = service.syncStatus();
        assertTrue(status.isCanSync(), "L1 + 有适配器才给用");
        assertEquals("mock", status.getAdapterCode());
        assertTrue(status.isMock(), "演示适配器必须标出来");
        assertTrue(status.getMessage().contains("演示"), "不能让用户以为这是真实教务数据");
    }

    @Test
    void policyOpenButNoAdapterStillBlocksSync() {
        TimetablePolicy open = new TimetablePolicy();
        open.setId(1L);
        open.setSchoolName("本校");
        open.setLevel((short) 1);
        open.setAdapterCode("not-registered");
        when(policyMapper.selectList(any())).thenReturn(java.util.List.of(open));

        var status = service.syncStatus();
        assertFalse(status.isCanSync());
        assertTrue(status.getMessage().contains("适配器"));
    }

    @Test
    void syncIsRejectedWhenPolicyIsClosed() {
        when(policyMapper.selectList(any())).thenReturn(java.util.List.of());

        var bo = new com.campus.bang.tool.dto.SyncBo();
        bo.setUserName("20220101");
        bo.setPassword("secret");
        assertEquals(1003, assertThrows(BizException.class, () -> service.sync(bo)).getCode());
        verify(mapper, never()).insert(any(Timetable.class));
    }

    @Test
    void syncReplacesOnlyPreviouslySyncedRows() {
        TimetablePolicy open = new TimetablePolicy();
        open.setId(1L);
        open.setSchoolName("本校");
        open.setLevel((short) 1);
        open.setAdapterCode("mock");
        when(policyMapper.selectList(any())).thenReturn(java.util.List.of(open));
        when(mapper.delete(any())).thenReturn(2);
        when(mapper.insert(any(Timetable.class))).thenReturn(1);

        var bo = new com.campus.bang.tool.dto.SyncBo();
        bo.setUserName("20220101");
        bo.setPassword("secret");

        var result = service.sync(bo);
        assertEquals(4, result.getCount(), "演示适配器返回 4 门课");
        assertTrue(result.isMock());
        assertTrue(result.getMessage().contains("演示数据"), "演示数据必须标注");
        assertNull(bo.getPassword(), "密码用完必须置空");
        verify(mapper).delete(any());
    }

    @Test
    void clearingSyncedDataKeepsManualEntries() {
        when(mapper.delete(any())).thenReturn(3);
        assertEquals(3, service.clearSynced());
        // 只按 source=3 删，手工与 CSV 的不动
        verify(mapper).delete(any());
    }

    @Test
    void levelOneRequiresGrantPartyAndDate() {
        when(policyMapper.selectList(any())).thenReturn(java.util.List.of());

        var bo = new com.campus.bang.tool.dto.PolicyBo();
        bo.setSchoolName("某校");
        bo.setLevel((short) 1);

        // 需要管理员会话
        SaSession session = mock(SaSession.class);
        when(session.get("role")).thenReturn(1);
        auth.when(StpUtil::getSession).thenReturn(session);

        assertEquals(1001, assertThrows(BizException.class,
                () -> service.savePolicy(null, bo)).getCode());
    }
}

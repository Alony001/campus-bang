package com.campus.bang.tool;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.bang.common.Authz;
import com.campus.bang.common.BizException;
import com.campus.bang.tool.dto.PolicyBo;
import com.campus.bang.tool.dto.TimetableBo;
import com.campus.bang.tool.dto.TimetableImportBo;
import com.campus.bang.tool.mapper.TimetableMapper;
import com.campus.bang.tool.mapper.TimetablePolicyMapper;
import com.campus.bang.tool.vo.CalendarVo;
import com.campus.bang.tool.vo.ImportResultVo;
import com.campus.bang.tool.vo.SyncResultVo;
import com.campus.bang.tool.vo.SyncStatusVo;
import com.campus.bang.tool.vo.TimetableWeekVo;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 课表。
 *
 * 三种录入方式都在这里：手动、CSV 导入、以及「教务同步」的入口状态查询。
 * 教务同步只返回状态，不做任何请求 —— 交付包里没有爬虫实现类，
 * 理由见《产品蓝图》D4 与《合规说明》第 2 节。
 */
@Service
@RequiredArgsConstructor
public class TimetableService {

    private final TimetableMapper timetableMapper;
    private final TimetablePolicyMapper policyMapper;
    private final TermCalendar termCalendar;
    private final ProviderRegistry providerRegistry;

    /** 我校的策略行，没有就现造一个 L0 */
    public TimetablePolicy currentPolicy() {
        List<TimetablePolicy> list = policyMapper.selectList(
                Wrappers.<TimetablePolicy>lambdaQuery().orderByAsc(TimetablePolicy::getId).last("limit 1"));
        if (list.isEmpty()) {
            TimetablePolicy p = new TimetablePolicy();
            p.setSchoolName("本校");
            p.setLevel((short) 0);
            p.setRemark("默认关闭：未与学校达成书面授权");
            p.setIsDeleted((short) 0);
            policyMapper.insert(p);
            return p;
        }
        return list.get(0);
    }

    /**
     * 同步能力状态。两个条件同时成立才给用：开关 L1 + 有可用适配器。
     * 缺一个就不显示入口 —— 「后台没开放权限就不给用」就落在这两行判断上。
     */
    public SyncStatusVo syncStatus() {
        TimetablePolicy policy = currentPolicy();
        String code = policy.getAdapterCode();
        var adapter = providerRegistry.find(code);
        boolean canSync = policy.getLevel() != null && policy.getLevel() == 1 && adapter.isPresent();

        SyncStatusVo vo = new SyncStatusVo();
        vo.setPolicyLevel(policy.getLevel());
        vo.setCanSync(canSync);
        adapter.ifPresent(p -> {
            vo.setAdapterCode(p.code());
            vo.setAdapterName(p.displayName());
            vo.setMock(p.code().startsWith("mock"));
        });

        if (policy.getLevel() == null || policy.getLevel() != 1) {
            vo.setMessage("本校未开通教务同步（L0 关闭）。课表请用 CSV 导入或手动录入。");
        } else if (adapter.isEmpty()) {
            vo.setMessage("已登记授权，但没有可用的同步适配器。课表请用 CSV 导入或手动录入。");
        } else if (vo.isMock()) {
            vo.setMessage("当前是演示适配器：返回示例课表，不连接任何教务系统。真实同步需接入学校授权适配器。");
        } else {
            vo.setMessage("已获学校授权，可以同步。同步只取你本人的课表，不保存教务密码。");
        }
        return vo;
    }

    /**
     * 一次性同步。
     *
     * 三个硬约束，缺一条这个功能就不该存在：
     * 1. 开关必须是 L1，否则 1003；
     * 2. 必须有可用适配器，否则 1005；
     * 3. 密码用完立即置空，不落库、不写日志、不进缓存。
     */
    @Transactional
    public SyncResultVo sync(com.campus.bang.tool.dto.SyncBo bo) {
        TimetablePolicy policy = currentPolicy();
        if (policy.getLevel() == null || policy.getLevel() != 1) {
            throw BizException.of(1003, "本校未开通教务同步，先用 CSV 导入或手动录入");
        }
        String code = bo.getAdapterCode() == null || bo.getAdapterCode().isBlank()
                ? policy.getAdapterCode() : bo.getAdapterCode();
        TimetableProvider provider = providerRegistry.find(code)
                .orElseThrow(() -> BizException.of(1005, "没有可用的同步适配器"));

        List<TimetableBo> courses;
        try {
            courses = provider.fetch(bo.getUserName(), bo.getPassword(), policy.getSchoolName());
        } catch (TimetableProvider.ProviderUnavailableException e) {
            throw BizException.of(1005, e.getMessage());
        } finally {
            // 用完即弃：这一行是「不留凭据」的落点，不要删
            bo.setPassword(null);
        }
        if (courses == null || courses.isEmpty()) {
            throw BizException.of(1005, "同步回来了 0 门课，可能学期还没开始");
        }

        // 只清掉上次同步的（source=3），手工录入与 CSV 导入的不动
        int removed = timetableMapper.delete(Wrappers.<Timetable>lambdaQuery()
                .eq(Timetable::getUserId, Authz.uid())
                .eq(Timetable::getSource, (short) 3));

        int inserted = 0;
        for (TimetableBo item : courses) {
            try {
                validate(item);
            } catch (BizException e) {
                continue;
            }
            Timetable t = new Timetable();
            t.setUserId(Authz.uid());
            apply(t, item);
            t.setSource((short) 3);
            t.setIsDeleted((short) 0);
            try {
                timetableMapper.insert(t);
                inserted++;
            } catch (DuplicateKeyException ignore) {
                // 同一格重复的课跳过，不让整次同步失败
            }
        }

        SyncResultVo vo = new SyncResultVo();
        vo.setCount(inserted);
        vo.setAdapterCode(provider.code());
        vo.setAdapterName(provider.displayName());
        vo.setMock(provider.code().startsWith("mock"));
        vo.setSyncedAt(LocalDateTime.now());
        vo.setMessage("同步完成：" + inserted + " 门课" + (removed > 0 ? "，替换了上次同步的 " + removed + " 条" : "")
                + (vo.isMock() ? "（演示数据）" : ""));
        return vo;
    }

    /** 解绑并清除已同步的数据。手工与 CSV 的不动 —— 撤销同步不该顺手删掉用户自己录的课 */
    public int clearSynced() {
        return timetableMapper.delete(Wrappers.<Timetable>lambdaQuery()
                .eq(Timetable::getUserId, Authz.uid())
                .eq(Timetable::getSource, (short) 3));
    }

    public List<Timetable> list(Short weekday) {
        return timetableMapper.selectList(Wrappers.<Timetable>lambdaQuery()
                .eq(Timetable::getUserId, Authz.uid())
                .eq(weekday != null, Timetable::getWeekday, weekday)
                .orderByAsc(Timetable::getWeekday)
                .orderByAsc(Timetable::getStartSection));
    }

    /** 一周视图。周次过滤在服务端做，前端不用自己算单双周。 */
    public TimetableWeekVo week(Integer week) {
        CalendarVo cal = termCalendar.today();
        int target = week == null || week < 1 ? Math.max(cal.getCurrentWeek(), 1)
                : Math.min(week, cal.getTotalWeeks());

        List<Timetable> all = list(null);
        List<Timetable> hit = new ArrayList<>();
        for (Timetable t : all) {
            if (activeInWeek(t, target)) {
                hit.add(t);
            }
        }
        hit.sort(Comparator.comparing(Timetable::getWeekday).thenComparing(Timetable::getStartSection));

        TimetableWeekVo vo = new TimetableWeekVo();
        vo.setWeek(target);
        vo.setCurrentWeek(cal.getCurrentWeek());
        vo.setTotalWeeks(cal.getTotalWeeks());
        vo.setList(hit);
        return vo;
    }

    /** 这门课在第 week 周上不上 */
    static boolean activeInWeek(Timetable t, int week) {
        short start = t.getWeekStart() == null ? 1 : t.getWeekStart();
        short end = t.getWeekEnd() == null ? 16 : t.getWeekEnd();
        if (week < start || week > end) {
            return false;
        }
        short type = t.getWeekType() == null ? 0 : t.getWeekType();
        if (type == 1) {
            return week % 2 == 1;
        }
        if (type == 2) {
            return week % 2 == 0;
        }
        return true;
    }

    public Long create(TimetableBo bo) {
        validate(bo);
        Timetable t = new Timetable();
        t.setUserId(Authz.uid());
        apply(t, bo);
        t.setSource((short) 1);
        t.setIsDeleted((short) 0);
        try {
            timetableMapper.insert(t);
        } catch (DuplicateKeyException e) {
            throw BizException.of(1001, "这个时间已经有「" + bo.getCourseName().trim() + "」了");
        }
        return t.getId();
    }

    public void update(Long id, TimetableBo bo) {
        Timetable exists = mustOwn(id);
        validate(bo);

        // 用 UpdateWrapper 而不是 updateById：要把 teacher / location 清空时必须能写 null
        int affected = timetableMapper.update(null, Wrappers.<Timetable>lambdaUpdate()
                .eq(Timetable::getId, exists.getId())
                .eq(Timetable::getUserId, Authz.uid())
                .set(Timetable::getCourseName, bo.getCourseName().trim())
                .set(Timetable::getTeacher, bo.getTeacher())
                .set(Timetable::getLocation, bo.getLocation())
                .set(Timetable::getWeekday, bo.getWeekday())
                .set(Timetable::getStartSection, bo.getStartSection())
                .set(Timetable::getEndSection, bo.getEndSection())
                .set(Timetable::getWeekStart, bo.getWeekStart() == null ? (short) 1 : bo.getWeekStart())
                .set(Timetable::getWeekEnd, bo.getWeekEnd() == null ? (short) 16 : bo.getWeekEnd())
                .set(Timetable::getWeekType, bo.getWeekType() == null ? (short) 0 : bo.getWeekType())
                .set(Timetable::getColor, bo.getColor() == null ? (short) 0 : bo.getColor())
                .set(Timetable::getUpdateBy, Authz.uid()));
        if (affected == 0) {
            throw BizException.of(1004, "这条课表已经不在了");
        }
    }

    public void delete(Long id) {
        mustOwn(id);
        timetableMapper.deleteById(id);
    }

    /**
     * CSV 导入。
     * replace（默认）：先清空本人课表再写，重复导入不会翻倍；
     * append：只追加，同名同格跳过。
     * 逐行报错，一行写错不影响其它行。
     */
    @Transactional
    public ImportResultVo importCsv(TimetableImportBo bo) {
        List<CsvTimetableParser.ParsedRow> rows = CsvTimetableParser.parse(bo.getCsv());
        if (rows.isEmpty()) {
            throw BizException.of(1001, "没解析出任何一行，检查一下格式");
        }

        ImportResultVo result = new ImportResultVo();
        boolean replace = !"append".equalsIgnoreCase(bo.getMode());

        if (replace) {
            // @TableLogic 会把 delete 变成 update is_deleted = 1，
            // 部分唯一索引（where is_deleted = 0）因此不会挡住重新插入
            result.setRemoved(timetableMapper.delete(Wrappers.<Timetable>lambdaQuery()
                    .eq(Timetable::getUserId, Authz.uid())));
        }

        for (CsvTimetableParser.ParsedRow row : rows) {
            if (!row.ok()) {
                result.addError(row.lineNo(), row.error());
                continue;
            }
            TimetableBo item = row.bo();
            Timetable t = new Timetable();
            t.setUserId(Authz.uid());
            apply(t, item);
            t.setSource((short) 2);
            t.setIsDeleted((short) 0);
            try {
                timetableMapper.insert(t);
                result.setInserted(result.getInserted() + 1);
            } catch (DuplicateKeyException e) {
                result.setSkipped(result.getSkipped() + 1);
            }
        }
        return result;
    }

    public String template() {
        return CsvTimetableParser.TEMPLATE;
    }

    public CalendarVo calendar() {
        return termCalendar.today();
    }

    // ---------------- 管理端：准入开关 ----------------

    public List<TimetablePolicy> policies() {
        Authz.requireAdmin();
        return policyMapper.selectList(
                Wrappers.<TimetablePolicy>lambdaQuery().orderByAsc(TimetablePolicy::getId));
    }

    /**
     * 改准入级别。L1 必须有授权方与授权日期 —— 没有凭据的「已授权」等于没有。
     * 每次修改写操作日志（控制器上 @Log），谁改的、改成什么都能查。
     */
    public void savePolicy(Long id, PolicyBo bo) {
        Authz.requireAdmin();
        short level = bo.getLevel() == null ? 0 : bo.getLevel();
        if (level == 1) {
            if (bo.getGrantParty() == null || bo.getGrantParty().isBlank()) {
                throw BizException.of(1001, "L1 必须填授权方");
            }
            if (bo.getGrantedAt() == null) {
                throw BizException.of(1001, "L1 必须填授权日期");
            }
        }
        LocalDate grantedAt = bo.getGrantedAt();

        if (id == null) {
            TimetablePolicy p = new TimetablePolicy();
            p.setSchoolName(bo.getSchoolName().trim());
            p.setLevel(level);
            p.setGrantParty(bo.getGrantParty());
            p.setGrantedAt(grantedAt);
            p.setCredentialRef(bo.getCredentialRef());
            p.setAdapterCode(bo.getAdapterCode());
            p.setRemark(bo.getRemark());
            p.setIsDeleted((short) 0);
            try {
                policyMapper.insert(p);
            } catch (DuplicateKeyException e) {
                throw BizException.of(1001, "这所学校已经登记过了");
            }
            return;
        }

        TimetablePolicy exists = policyMapper.selectById(id);
        if (exists == null) {
            throw BizException.of(1004, "这条策略不在了");
        }
        policyMapper.update(null, Wrappers.<TimetablePolicy>lambdaUpdate()
                .eq(TimetablePolicy::getId, id)
                .set(TimetablePolicy::getSchoolName, bo.getSchoolName().trim())
                .set(TimetablePolicy::getLevel, level)
                .set(TimetablePolicy::getGrantParty, bo.getGrantParty())
                .set(TimetablePolicy::getGrantedAt, grantedAt)
                .set(TimetablePolicy::getCredentialRef, bo.getCredentialRef())
                .set(TimetablePolicy::getAdapterCode, bo.getAdapterCode())
                .set(TimetablePolicy::getRemark, bo.getRemark())
                .set(TimetablePolicy::getUpdateBy, StpUtil.getLoginIdAsLong()));
    }

    // ---------------- 内部 ----------------

    private void apply(Timetable t, TimetableBo bo) {
        t.setCourseName(bo.getCourseName().trim());
        t.setTeacher(bo.getTeacher() == null || bo.getTeacher().isBlank() ? null : bo.getTeacher().trim());
        t.setLocation(bo.getLocation() == null || bo.getLocation().isBlank() ? null : bo.getLocation().trim());
        t.setWeekday(bo.getWeekday());
        t.setStartSection(bo.getStartSection());
        t.setEndSection(bo.getEndSection());
        t.setWeekStart(bo.getWeekStart() == null ? (short) 1 : bo.getWeekStart());
        t.setWeekEnd(bo.getWeekEnd() == null ? (short) 16 : bo.getWeekEnd());
        t.setWeekType(bo.getWeekType() == null ? (short) 0 : bo.getWeekType());
        t.setColor(bo.getColor() == null ? (short) 0 : bo.getColor());
    }

    /** 跨字段校验：注解管不了的顺序关系放这里 */
    static void validate(TimetableBo bo) {
        if (bo.getEndSection() < bo.getStartSection()) {
            throw BizException.of(1001, "结束节不能早于开始节");
        }
        short ws = bo.getWeekStart() == null ? 1 : bo.getWeekStart();
        short we = bo.getWeekEnd() == null ? 16 : bo.getWeekEnd();
        if (we < ws) {
            throw BizException.of(1001, "结束周不能早于起始周");
        }
    }

    private Timetable mustOwn(Long id) {
        Timetable t = timetableMapper.selectById(id);
        if (t == null) {
            throw BizException.of(1004, "这条课表已经不在了");
        }
        if (!t.getUserId().equals(Authz.uid())) {
            throw BizException.of(1003, "这不是你的课表");
        }
        return t;
    }
}

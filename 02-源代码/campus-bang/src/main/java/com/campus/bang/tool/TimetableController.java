package com.campus.bang.tool;

import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import com.campus.bang.tool.dto.PolicyBo;
import com.campus.bang.tool.dto.SyncBo;
import com.campus.bang.tool.dto.TimetableBo;
import com.campus.bang.tool.dto.TimetableImportBo;
import com.campus.bang.tool.vo.CalendarVo;
import com.campus.bang.tool.vo.ImportResultVo;
import com.campus.bang.tool.vo.SyncResultVo;
import com.campus.bang.tool.vo.SyncStatusVo;
import com.campus.bang.tool.vo.TimetableWeekVo;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 课表与校历。
 *
 * 没有「同步教务」接口，这是有意的：交付包内不含任何爬虫实现，
 * 只提供 CSV 导入与手动录入。为什么这样取舍写在《产品蓝图》D4。
 */
@RestController
@RequestMapping("/api/tools")
@RequiredArgsConstructor
public class TimetableController {

    private final TimetableService timetableService;

    /** 校历：开学日期、总周数、当前教学周 */
    @GetMapping("/calendar")
    public R<CalendarVo> calendar() {
        return R.ok(timetableService.calendar());
    }

    /** 课表全部条目，可按星期筛 */
    @GetMapping("/timetable")
    public R<List<Timetable>> list(@RequestParam(required = false) Short weekday) {
        return R.ok(timetableService.list(weekday));
    }

    /** 一周视图：只返回该周有效的课，单双周已在服务端过滤 */
    @GetMapping("/timetable/week")
    public R<TimetableWeekVo> week(@RequestParam(required = false) Integer week) {
        return R.ok(timetableService.week(week));
    }

    /** 同步能力状态：开关 L1 + 有适配器 才为 true */
    @GetMapping("/timetable/sync-status")
    public R<SyncStatusVo> syncStatus() {
        return R.ok(timetableService.syncStatus());
    }

    /**
     * 一次性同步课表。
     *
     * 密码只用于本次调用，服务端用完立即置空；不落库、不写日志（日志里该字段被打码）、
     * 不进缓存。要再同步必须重新输入。
     */
    @Log(title = "课表同步", businessType = 1)
    @PostMapping("/timetable/sync")
    public R<SyncResultVo> sync(@Valid @RequestBody SyncBo bo) {
        return R.ok(timetableService.sync(bo));
    }

    /** 解绑并清除已同步的数据（手工与 CSV 导入的保留） */
    @Log(title = "课表解绑", businessType = 3)
    @DeleteMapping("/timetable/sync")
    public R<Integer> clearSynced() {
        return R.ok(timetableService.clearSynced());
    }

    /** CSV 模板，直接下载当示例 */
    @GetMapping(value = "/timetable/template", produces = "text/csv;charset=UTF-8")
    public String template() {
        return timetableService.template();
    }

    @Log(title = "课表", businessType = 1)
    @PostMapping("/timetable")
    public R<Long> create(@Valid @RequestBody TimetableBo bo) {
        return R.ok(timetableService.create(bo));
    }

    @Log(title = "课表", businessType = 2)
    @PutMapping("/timetable/{id}")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody TimetableBo bo) {
        timetableService.update(id, bo);
        return R.ok();
    }

    @Log(title = "课表", businessType = 3)
    @DeleteMapping("/timetable/{id}")
    public R<Void> delete(@PathVariable Long id) {
        timetableService.delete(id);
        return R.ok();
    }

    @Log(title = "课表导入", businessType = 1)
    @PostMapping(value = "/timetable/import", consumes = MediaType.APPLICATION_JSON_VALUE)
    public R<ImportResultVo> importCsv(@Valid @RequestBody TimetableImportBo bo) {
        return R.ok(timetableService.importCsv(bo));
    }

    // ---------------- 管理端：教务同步准入开关 ----------------

    @GetMapping("/admin/policies")
    public R<List<TimetablePolicy>> policies() {
        return R.ok(timetableService.policies());
    }

    /** id 传 0 表示新建 */
    @Log(title = "教务准入开关", businessType = 2)
    @PutMapping("/admin/policies/{id}")
    public R<Void> savePolicy(@PathVariable Long id, @Valid @RequestBody PolicyBo bo) {
        timetableService.savePolicy(id == 0 ? null : id, bo);
        return R.ok();
    }
}

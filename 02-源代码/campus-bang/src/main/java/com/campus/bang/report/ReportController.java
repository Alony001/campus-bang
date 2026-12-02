package com.campus.bang.report;

import com.campus.bang.common.PageResult;
import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import com.campus.bang.report.dto.HandleBo;
import com.campus.bang.report.dto.ReportBo;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 举报入口与审核后台 */
@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    @Log(title = "举报", businessType = 1)
    @PostMapping
    public R<Long> create(@Valid @RequestBody ReportBo bo) {
        return R.ok(reportService.create(bo));
    }

    @GetMapping("/mine")
    public R<List<Report>> mine() {
        return R.ok(reportService.mine());
    }

    /** 审核队列，仅管理员 */
    @GetMapping("/admin")
    public R<PageResult<Report>> admin(@RequestParam(required = false) Short status,
                                       @RequestParam(defaultValue = "1") long page,
                                       @RequestParam(defaultValue = "20") long size) {
        long safeSize = Math.min(Math.max(size, 1), 50);
        return R.ok(reportService.adminPage(status, Math.max(page, 1), safeSize));
    }

    @Log(title = "举报处置", businessType = 2)
    @PutMapping("/admin/{id}/handle")
    public R<Void> handle(@PathVariable Long id, @Valid @RequestBody HandleBo bo) {
        reportService.handle(id, bo);
        return R.ok();
    }

    /** 待处理数量，给导航红点用 */
    @GetMapping("/admin/pending-count")
    public R<Long> pending() {
        return R.ok(reportService.pendingCount());
    }

    /** 公示列表：公开可读，只给「判了什么」，不给是谁 */
    @cn.dev33.satoken.annotation.SaIgnore
    @GetMapping("/public")
    public R<PageResult<com.campus.bang.report.vo.PublicReportVo>> publicList(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        long safeSize = Math.min(Math.max(size, 1), 50);
        return R.ok(reportService.publicList(Math.max(page, 1), safeSize));
    }

    /** 公示 / 取消公示 */
    @Log(title = "处置公示", businessType = 2)
    @PutMapping("/admin/{id}/publish")
    public R<Void> publish(@PathVariable Long id, @RequestParam boolean published) {
        reportService.publish(id, published);
        return R.ok();
    }
}

package com.campus.bang.stats;

import com.campus.bang.common.Authz;
import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import com.campus.bang.stats.vo.AdminStatsVo;
import com.campus.bang.stats.vo.AuthorStatsVo;
import com.campus.bang.stats.vo.WorkbenchVo;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/**
 * 数据与洞察。
 * 三个角色三个接口，不合并成一个「万能图表接口」—— 它们要回答的问题完全不同。
 */
@RestController
@RequestMapping("/api/stats")
@RequiredArgsConstructor
public class StatsController {

    private final StatsService statsService;

    /** 作者面板：我发的东西有没有人理 */
    @GetMapping("/author")
    public R<AuthorStatsVo> author() {
        return R.ok(statsService.author());
    }

    /** 学生工作台：我的事办到哪一步了 */
    @GetMapping("/workbench")
    public R<WorkbenchVo> workbench() {
        return R.ok(statsService.workbench());
    }

    /** 管理员看板：系统哪里在空转。days 夹在 7—30 */
    @GetMapping("/admin")
    public R<AdminStatsVo> admin(@RequestParam(defaultValue = "7") int days) {
        return R.ok(statsService.admin(days));
    }

    /** 手动补算某天快照，只允许今天以前；定时任务每天 00:10 自动跑一次 */
    @Log(title = "统计快照", businessType = 1)
    @PostMapping("/admin/snapshot")
    public R<Void> snapshot(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        // 权限拦在入口这一层：Service 里的 snapshot 也要给定时任务用，那里没有登录上下文
        Authz.requireAdmin();
        statsService.snapshot(date);
        return R.ok();
    }
}

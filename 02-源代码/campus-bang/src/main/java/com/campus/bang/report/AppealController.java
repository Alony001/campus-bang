package com.campus.bang.report;

import com.campus.bang.common.PageResult;
import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import com.campus.bang.report.dto.AppealBo;
import com.campus.bang.report.dto.ReviewBo;
import com.campus.bang.report.vo.PenaltyVo;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 举报申诉：用户申诉、看自己受的处置；管理员复核 */
@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class AppealController {

    private final AppealService appealService;

    /** 提交申诉。一人一案一次，重复提交返回 1001 */
    @Log(title = "举报申诉", businessType = 1)
    @PostMapping("/{id}/appeal")
    public R<Long> appeal(@PathVariable Long id, @Valid @RequestBody AppealBo bo) {
        return R.ok(appealService.appeal(id, bo.getReason()));
    }

    /** 我受到的处置与申诉状态。不返回举报人是谁 */
    @GetMapping("/penalties")
    public R<List<PenaltyVo>> penalties() {
        return R.ok(appealService.myPenalties());
    }

    /** 复核队列，仅管理员 */
    @GetMapping("/admin/appeals")
    public R<PageResult<ReportAppeal>> adminList(@RequestParam(required = false) Short status,
                                                 @RequestParam(defaultValue = "1") long page,
                                                 @RequestParam(defaultValue = "20") long size) {
        long safeSize = Math.min(Math.max(size, 1), 50);
        return R.ok(appealService.adminList(status, Math.max(page, 1), safeSize));
    }

    /** 复核。原处置人不能改自己的案子（1003） */
    @Log(title = "申诉复核", businessType = 2)
    @PutMapping("/admin/appeals/{id}/review")
    public R<Void> review(@PathVariable Long id, @Valid @RequestBody ReviewBo bo) {
        appealService.review(id, bo.getDecision(), bo.getNote());
        return R.ok();
    }
}

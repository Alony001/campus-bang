package com.campus.bang.tool;

import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import com.campus.bang.tool.dto.DeadlineBo;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 作业与 DDL 提醒 */
@RestController
@RequestMapping("/api/tools/deadlines")
@RequiredArgsConstructor
public class DeadlineController {

    private final DeadlineService deadlineService;

    @GetMapping
    public R<List<Deadline>> list(@RequestParam(required = false) Short done) {
        return R.ok(deadlineService.list(done));
    }

    /** 首页倒计时：只取未完成、最急的几条 */
    @GetMapping("/upcoming")
    public R<List<Deadline>> upcoming(@RequestParam(defaultValue = "3") int limit) {
        return R.ok(deadlineService.upcoming(limit));
    }

    @Log(title = "DDL 提醒", businessType = 1)
    @PostMapping
    public R<Long> create(@Valid @RequestBody DeadlineBo bo) {
        return R.ok(deadlineService.create(bo));
    }

    @Log(title = "DDL 提醒", businessType = 2)
    @PutMapping("/{id}")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody DeadlineBo bo) {
        deadlineService.update(id, bo);
        return R.ok();
    }

    @Log(title = "DDL 提醒", businessType = 2)
    @PutMapping("/{id}/done")
    public R<Void> toggleDone(@PathVariable Long id, @RequestParam Short done) {
        deadlineService.toggleDone(id, done);
        return R.ok();
    }

    @Log(title = "DDL 提醒", businessType = 3)
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        deadlineService.delete(id);
        return R.ok();
    }
}

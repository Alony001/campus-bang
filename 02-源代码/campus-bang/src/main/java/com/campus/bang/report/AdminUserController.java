package com.campus.bang.report;

import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 管理端的用户处置：封禁与解封 */
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final ReportService reportService;

    /** status：0 封禁 1 正常 */
    @Log(title = "用户封禁", businessType = 2)
    @PutMapping("/{id}/status")
    public R<Void> setStatus(@PathVariable Long id, @RequestParam Short status) {
        reportService.setUserStatus(id, status);
        return R.ok();
    }

    /** role：0 学生 1 管理员。改完对方要重新登录才生效 */
    @Log(title = "用户角色", businessType = 2)
    @PutMapping("/{id}/role")
    public R<Void> setRole(@PathVariable Long id, @RequestParam Short role) {
        reportService.setUserRole(id, role);
        return R.ok();
    }
}

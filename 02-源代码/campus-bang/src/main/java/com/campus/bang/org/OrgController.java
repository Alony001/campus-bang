package com.campus.bang.org;

import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import com.campus.bang.org.dto.OrgBo;
import com.campus.bang.org.vo.OrgVo;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 组织：班级 / 课程 / 社团 */
@RestController
@RequestMapping("/api/orgs")
@RequiredArgsConstructor
public class OrgController {

    private final OrgService orgService;

    /** 全部组织，可传 type=class|course|club */
    @GetMapping
    public R<List<OrgVo>> list(@RequestParam(required = false) String type) {
        return R.ok(orgService.list(type));
    }

    /** 我加入的 */
    @GetMapping("/mine")
    public R<List<OrgVo>> mine() {
        return R.ok(orgService.mine());
    }

    @GetMapping("/{id}")
    public R<OrgVo> detail(@PathVariable Long id) {
        return R.ok(orgService.detail(id));
    }

    @Log(title = "组织", businessType = 1)
    @PostMapping
    public R<Long> create(@Valid @RequestBody OrgBo bo) {
        return R.ok(orgService.create(bo));
    }

    @Log(title = "组织", businessType = 2)
    @PutMapping("/{id}")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody OrgBo bo) {
        orgService.update(id, bo);
        return R.ok();
    }

    /** 加入。需审核的组织返回 pending=true */
    @Log(title = "组织", businessType = 1)
    @PostMapping("/{id}/join")
    public R<Map<String, Object>> join(@PathVariable Long id) {
        return R.ok(orgService.join(id));
    }

    @Log(title = "组织", businessType = 3)
    @DeleteMapping("/{id}/join")
    public R<Void> leave(@PathVariable Long id) {
        orgService.leave(id);
        return R.ok();
    }

    /** 成员列表。负责人能看到待审核的人 */
    @GetMapping("/{id}/members")
    public R<List<Map<String, Object>>> members(@PathVariable Long id) {
        return R.ok(orgService.members(id));
    }

    /** 审核。approve=false 直接删申请，拒绝了还能再申请 */
    @Log(title = "组织审核", businessType = 2)
    @PutMapping("/{id}/members/{userId}")
    public R<Void> review(@PathVariable Long id, @PathVariable Long userId,
                          @RequestParam(defaultValue = "true") boolean approve) {
        orgService.review(id, userId, approve);
        return R.ok();
    }
}

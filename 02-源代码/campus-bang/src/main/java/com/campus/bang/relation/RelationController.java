package com.campus.bang.relation;

import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import com.campus.bang.relation.vo.ContactVo;
import com.campus.bang.relation.vo.UserProfileVo;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 个人主页、关注、通讯录、黑名单 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class RelationController {

    private final RelationService relationService;

    /** 个人主页：只给公开信息，不返回邮箱与学号 */
    @GetMapping("/users/{id}")
    public R<UserProfileVo> profile(@PathVariable Long id) {
        return R.ok(relationService.profile(id));
    }

    @Log(title = "关注", businessType = 1)
    @PostMapping("/users/{id}/follow")
    public R<Map<String, Object>> follow(@PathVariable Long id) {
        return R.ok(relationService.follow(id));
    }

    @Log(title = "关注", businessType = 3)
    @DeleteMapping("/users/{id}/follow")
    public R<Map<String, Object>> unfollow(@PathVariable Long id) {
        return R.ok(relationService.unfollow(id));
    }

    @Log(title = "黑名单", businessType = 1)
    @PostMapping("/users/{id}/block")
    public R<Void> block(@PathVariable Long id) {
        relationService.block(id);
        return R.ok();
    }

    @Log(title = "黑名单", businessType = 3)
    @DeleteMapping("/users/{id}/block")
    public R<Void> unblock(@PathVariable Long id) {
        relationService.unblock(id);
        return R.ok();
    }

    // ---------------- 通讯录 ----------------

    @GetMapping("/relations/following")
    public R<List<ContactVo>> following() {
        return R.ok(relationService.followingList());
    }

    @GetMapping("/relations/followers")
    public R<List<ContactVo>> followers() {
        return R.ok(relationService.followerList());
    }

    @GetMapping("/contacts")
    public R<List<ContactVo>> contacts() {
        return R.ok(relationService.contacts());
    }

    /** 别人申请我的，待处理 */
    @GetMapping("/contacts/requests")
    public R<List<ContactVo>> requests() {
        return R.ok(relationService.requests());
    }

    /** body：targetId、remark（可选） */
    @Log(title = "好友申请", businessType = 1)
    @PostMapping("/contacts")
    public R<Long> apply(@RequestBody Map<String, Object> body) {
        Long targetId = body.get("targetId") == null ? null : Long.valueOf(String.valueOf(body.get("targetId")));
        String remark = body.get("remark") == null ? null : String.valueOf(body.get("remark"));
        if (remark != null && remark.length() > 30) {
            throw com.campus.bang.common.BizException.of(1001, "备注最多 30 字");
        }
        return R.ok(relationService.apply(targetId, remark));
    }

    @Log(title = "好友申请", businessType = 2)
    @PutMapping("/contacts/{id}/accept")
    public R<Void> accept(@PathVariable Long id) {
        relationService.accept(id);
        return R.ok();
    }

    @Log(title = "好友申请", businessType = 2)
    @PutMapping("/contacts/{id}/reject")
    public R<Void> reject(@PathVariable Long id) {
        relationService.reject(id);
        return R.ok();
    }

    @Log(title = "通讯录", businessType = 3)
    @DeleteMapping("/contacts/{id}")
    public R<Void> remove(@PathVariable Long id) {
        relationService.remove(id);
        return R.ok();
    }

    @Log(title = "通讯录", businessType = 2)
    @PutMapping("/contacts/{id}/remark")
    public R<Void> remark(@PathVariable Long id, @RequestBody Map<String, String> body) {
        relationService.updateRemark(id, body.get("remark"));
        return R.ok();
    }
}

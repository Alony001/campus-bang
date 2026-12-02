package com.campus.bang.join;

import com.campus.bang.common.PageResult;
import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import com.campus.bang.post.Post;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 组队报名 */
@RestController
@RequestMapping("/api/posts")
@RequiredArgsConstructor
public class JoinController {

    private final PostJoinService joinService;

    /** 报名。返回最新人数与是否因满员自动关闭 */
    @Log(title = "组队报名", businessType = 1)
    @PostMapping("/{id}/join")
    public R<Map<String, Object>> join(@PathVariable Long id) {
        return R.ok(joinService.join(id));
    }

    @Log(title = "组队报名", businessType = 3)
    @DeleteMapping("/{id}/join")
    public R<Map<String, Object>> leave(@PathVariable Long id) {
        return R.ok(joinService.leave(id));
    }

    /** 报名名单 */
    @GetMapping("/{id}/joins")
    public R<List<PostJoin>> list(@PathVariable Long id) {
        return R.ok(joinService.list(id));
    }

    /** 我报名的帖子 */
    @GetMapping("/joined")
    public R<PageResult<Post>> myJoined(@RequestParam(defaultValue = "1") long page,
                                        @RequestParam(defaultValue = "10") long size) {
        long safeSize = Math.min(Math.max(size, 1), 50);
        return R.ok(joinService.myJoined(Math.max(page, 1), safeSize));
    }
}

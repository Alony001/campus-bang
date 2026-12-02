package com.campus.bang.comment;

import cn.dev33.satoken.annotation.SaIgnore;
import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/posts/{postId}/comments")
@RequiredArgsConstructor
public class CommentController {

    private final CommentService commentService;

    /** 游客可看评论 */
    @SaIgnore
    @GetMapping
    public R<List<Comment>> list(@PathVariable Long postId) {
        return R.ok(commentService.listByPost(postId));
    }

    @Log(title = "评论", businessType = 1)
    @PostMapping
    public R<Long> create(@PathVariable Long postId, @RequestBody Map<String, Object> body) {
        String content = body.get("content") == null ? null : String.valueOf(body.get("content"));
        Long parentId = body.get("parentId") == null ? null : Long.valueOf(String.valueOf(body.get("parentId")));
        return R.ok(commentService.create(postId, parentId, content));
    }

    @PutMapping("/{id}")
    public R<Void> update(@PathVariable Long postId, @PathVariable Long id,
                          @RequestBody Map<String, Object> body) {
        String content = body.get("content") == null ? null : String.valueOf(body.get("content"));
        commentService.update(postId, id, content);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long postId, @PathVariable Long id) {
        commentService.delete(postId, id);
        return R.ok();
    }
}

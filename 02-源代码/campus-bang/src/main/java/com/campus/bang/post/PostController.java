package com.campus.bang.post;

import cn.dev33.satoken.annotation.SaIgnore;
import com.campus.bang.common.BizException;
import com.campus.bang.common.PageResult;
import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import com.campus.bang.post.dto.PostBo;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/posts")
@RequiredArgsConstructor
public class PostController {

    private final PostService postService;
    private final com.campus.bang.relation.RelationService relationService;

    /** 游客可浏览首页；feed=following 时只看我关注的人 */
    @SaIgnore
    @GetMapping
    public R<PageResult<Post>> page(@RequestParam(required = false) String board,
                                    @RequestParam(required = false) String keyword,
                                    @RequestParam(required = false) Short status,
                                    @RequestParam(required = false) String category,
                                    @RequestParam(required = false) Double maxPrice,
                                    @RequestParam(required = false) Long authorId,
                                    @RequestParam(required = false) Long orgId,
                                    @RequestParam(required = false, defaultValue = "") String feed,
                                    @RequestParam(required = false, defaultValue = "false") boolean today,
                                    @RequestParam(required = false, defaultValue = "new") String sort,
                                    @RequestParam(defaultValue = "1") long page,
                                    @RequestParam(defaultValue = "10") long size) {
        long safeSize = Math.min(Math.max(size, 1), 50);
        String safeKeyword = keyword == null ? null : keyword.trim();
        if (safeKeyword != null && safeKeyword.length() > 50) {
            throw BizException.of(1001, "关键词最多 50 字");
        }
        String safeCategory = category == null ? null : category.trim();
        if (safeCategory != null && safeCategory.length() > 32) {
            throw BizException.of(1001, "分类最多 32 字");
        }
        if (maxPrice != null && (maxPrice < 0 || maxPrice > 1_000_000)) {
            throw BizException.of(1001, "价格上限不在合理范围");
        }
        if ("following".equalsIgnoreCase(feed)) {
            // 关注流要登录：游客没有关注关系，直接 1002 比返回空列表更诚实
            if (!cn.dev33.satoken.stp.StpUtil.isLogin()) {
                throw BizException.of(1002, "登录后能看关注的人发的事");
            }
            return R.ok(postService.pageByAuthors(relationService.followingIds(), board,
                    Math.max(page, 1), safeSize));
        }
        if (authorId != null) {
            // 个人主页的「他发的事」
            return R.ok(postService.pageByAuthors(java.util.List.of(authorId), board,
                    Math.max(page, 1), safeSize));
        }
        if (orgId != null) {
            // 圈内帖：只有成员能看，非成员 1003
            return R.ok(postService.pageByOrg(orgId, Math.max(page, 1), safeSize));
        }
        return R.ok(postService.page(board, safeKeyword, status, safeCategory, maxPrice, today, sort,
                Math.max(page, 1), safeSize));
    }

    /** 某个板块下实际用过的分类，给搜索页生成筛选选项 */
    @SaIgnore
    @GetMapping("/categories")
    public R<java.util.List<String>> categories(@RequestParam(required = false) String board) {
        return R.ok(postService.categories(board));
    }

    /** 我的发布 */
    @GetMapping("/mine")
    public R<PageResult<Post>> mine(@RequestParam(required = false) Short status,
                                    @RequestParam(defaultValue = "1") long page,
                                    @RequestParam(defaultValue = "10") long size) {
        long safeSize = Math.min(Math.max(size, 1), 50);
        return R.ok(postService.mine(status, Math.max(page, 1), safeSize));
    }

    /** 游客可看详情 */
    @SaIgnore
    @GetMapping("/{id}")
    public R<Post> detail(@PathVariable Long id) {
        return R.ok(postService.detail(id));
    }

    /** P4 相似帖：同板块近 30 天，按同分类 + 标题共现词打分 */
    @SaIgnore
    @GetMapping("/{id}/similar")
    public R<java.util.List<Post>> similar(@PathVariable Long id,
                                           @RequestParam(defaultValue = "5") int limit) {
        return R.ok(postService.similar(id, limit));
    }

    @Log(title = "帖子", businessType = 1)
    @PostMapping
    public R<Long> create(@Valid @RequestBody PostBo bo) {
        return R.ok(postService.create(bo));
    }

    @Log(title = "帖子", businessType = 2)
    @PutMapping("/{id}")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody PostBo bo) {
        postService.update(id, bo);
        return R.ok();
    }

    @Log(title = "帖子", businessType = 3)
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        postService.delete(id);
        return R.ok();
    }

    /** target：2 已办结 / 3 已撤回 / 4 已过期 */
    @Log(title = "帖子状态", businessType = 2)
    @PutMapping("/{id}/status")
    public R<Void> changeStatus(@PathVariable Long id, @RequestParam Short target) {
        postService.changeStatus(id, target);
        return R.ok();
    }
}

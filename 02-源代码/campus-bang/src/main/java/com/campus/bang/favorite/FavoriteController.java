package com.campus.bang.favorite;

import com.campus.bang.common.PageResult;
import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import com.campus.bang.post.Post;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/posts")
@RequiredArgsConstructor
public class FavoriteController {

    private final FavoriteService favoriteService;

    /** 切换收藏，返回最新状态与计数 */
    @Log(title = "收藏", businessType = 2)
    @PostMapping("/{id}/favorite")
    public R<Map<String, Object>> toggle(@PathVariable Long id) {
        return R.ok(favoriteService.toggle(id));
    }

    @GetMapping("/{id}/favorite")
    public R<Boolean> state(@PathVariable Long id) {
        return R.ok(favoriteService.isFavorited(id));
    }

    /** 我的收藏：状态有变化的（已办结/已过期）由前端置顶 */
    @GetMapping("/favorites")
    public R<PageResult<Post>> page(@RequestParam(defaultValue = "1") long page,
                                    @RequestParam(defaultValue = "10") long size) {
        long safeSize = Math.min(Math.max(size, 1), 50);
        return R.ok(favoriteService.page(Math.max(page, 1), safeSize));
    }
}

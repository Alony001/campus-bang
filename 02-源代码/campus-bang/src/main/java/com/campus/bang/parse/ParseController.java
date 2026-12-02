package com.campus.bang.parse;

import com.campus.bang.common.R;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/parse")
@RequiredArgsConstructor
public class ParseController {

    private final ParseService parseService;

    /** P1 预览：不落库，发帖页可以边输边看抽出了什么；同时带 P2 发布前提示 */
    @PostMapping("/preview")
    public R<Map<String, Object>> preview(@RequestBody Map<String, String> body) {
        return R.ok(parseService.preview(body.get("title"), body.get("content")));
    }

    /**
     * P3 查询解析：「南区 30 以内」→ 关键词 + 价格上限 + 地点。
     * 前端只把它当**建议**：解析出来的条件用户点了才生效，不自动套用。
     *
     * 对游客开放：搜索页本来就允许游客用，而这里只跑本地规则，不读任何用户数据。
     */
    @cn.dev33.satoken.annotation.SaIgnore
    @GetMapping("/query")
    public R<Map<String, Object>> query(@RequestParam String q) {
        return R.ok(parseService.parseQuery(q));
    }
}

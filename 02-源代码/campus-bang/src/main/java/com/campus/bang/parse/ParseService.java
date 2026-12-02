package com.campus.bang.parse;

import com.campus.bang.parse.mapper.ParseLogMapper;
import com.campus.bang.post.Post;
import com.campus.bang.post.mapper.PostMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 规则解析的落地：抽槽位 → 回填帖子 → 记日志。
 * 解析失败不能影响发帖，所以整体 try-catch，出错只记日志不抛。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ParseService {

    private final ParseLogMapper parseLogMapper;
    private final PostMapper postMapper;
    private final ObjectMapper objectMapper;
    private final com.campus.bang.guard.SensitiveWordFilter sensitiveWordFilter;

    /** 发帖后调用：解析并回填 b_post，同时写一条 b_parse_log */
    public void analyzePost(Post post) {
        long start = System.currentTimeMillis();
        RuleEngine.Result r = RuleEngine.extract(post.getTitle(), post.getContent());
        int cost = (int) (System.currentTimeMillis() - start);
        int version = post.getContentVersion() == null ? 0 : post.getContentVersion();

        try {
            String json = toJson(r.slots);
            // 乐观锁：只有正文版本没变才写回。两个标签页同时编辑时，晚到的旧结果影响 0 行
            int updated = postMapper.updateParsed(post.getId(), json, r.summary, version);
            if (updated == 0) {
                log.info("解析结果已过期，丢弃 postId={} version={}", post.getId(), version);
                parseLogMapper.insertLog(
                        post.getUserId(), "EXTRACT", "post", post.getId(),
                        md5(post.getTitle() + post.getContent()),
                        String.join(",", r.hits), r.hitCount(), json, cost, 3);
                return;
            }
            post.setParsedSummary(r.summary);

            parseLogMapper.insertLog(
                    post.getUserId(), "EXTRACT", "post", post.getId(),
                    md5(post.getTitle() + post.getContent()),
                    String.join(",", r.hits), r.hitCount(),
                    json, cost, r.hitCount() > 0 ? 1 : 2);
        } catch (Exception e) {
            // 解析是增强，不是主链路，失败不能挡住发帖
            log.warn("帖子解析失败 postId={}", post.getId(), e);
            try {
                parseLogMapper.insertLog(post.getUserId(), "EXTRACT", "post", post.getId(),
                        md5(post.getTitle() + post.getContent()), "", 0, "{}", cost, 3);
            } catch (Exception ignore) {
                // 日志也失败就算了
            }
        }
    }

    /** 只预览不落库，发帖页可以用它实时提示「已归到二手」 */
    public Map<String, Object> preview(String title, String content) {
        RuleEngine.Result r = RuleEngine.extract(title, content);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("board", r.board);
        out.put("slots", r.slots);
        out.put("hits", r.hits);
        out.put("summary", r.summary);
        out.put("hitCount", r.hitCount());
        // P2 发布前提示：只提示不拒绝，发不发由用户决定
        out.put("hints", sensitiveWordFilter.hints(title, content));
        return out;
    }

    /**
     * P3 查询解析。把「南区 30 以内」拆成 关键词 + 价格上限 + 地点。
     * 命中与否都记一条 QUERY 日志 —— 这是唯一能验证「规则够不够用」的手段。
     */
    public Map<String, Object> parseQuery(String q) {
        long start = System.currentTimeMillis();
        RuleEngine.Query r = RuleEngine.parseQuery(q);
        int cost = (int) (System.currentTimeMillis() - start);

        boolean hit = r.maxPrice != null || r.location != null;
        try {
            parseLogMapper.insertLog(null, "QUERY", "query", null, md5(q == null ? "" : q),
                    hit ? "query@price+place" : "", hit ? 1 : 0,
                    toJson(r.slots), cost, hit ? 1 : 2);
        } catch (Exception e) {
            log.warn("查询解析日志写入失败", e);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("keyword", r.keyword);
        out.put("maxPrice", r.maxPrice);
        out.put("location", r.location);
        out.put("board", r.board);
        out.put("slots", r.slots);
        return out;
    }

    private String toJson(Object o) {
        try {
            return objectMapper.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    private String md5(String s) {
        return DigestUtils.md5DigestAsHex(s.getBytes(StandardCharsets.UTF_8));
    }
}

package com.campus.bang.guard;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 发布前提示（D6 P2）。
 *
 * **只提示，不拒绝。** 这是产品原则不是技术限制：误判一个正常帖子（比如教材里带了个价格链接）
 * 比放过一条广告更伤。所以这里返回的是「建议改一下」，最终发不发由用户决定。
 *
 * 词表放配置（campus.sensitive-words），不硬编码 —— 词表是要长期维护的东西。
 */
@Slf4j
@Component
public class SensitiveWordFilter {

    /**
     * 内置兜底词表。
     *
     * 为什么要有兜底：配置读不到时如果退化成空表，等于**静默关掉**内容检查 ——
     * 这种「配置错一个字符就失去保护」的设计本身就是漏洞。空表不是安全默认值。
     */
    private static final List<String> DEFAULT_WORDS = List.of(
            "代写", "代考", "刷单", "返利", "网贷", "校园贷", "赌博", "博彩", "色情", "裸聊");

    /** 联系方式外露：手机号、微信、QQ、二维码 */
    private static final Pattern PHONE = Pattern.compile("1[3-9]\\d{9}");
    private static final Pattern WECHAT = Pattern.compile(
            "(微信|weixin|wx|vx|v信)\\s*[:：]?\\s*[A-Za-z0-9_-]{4,}", Pattern.CASE_INSENSITIVE);
    private static final Pattern QQ = Pattern.compile(
            "(qq|扣扣)\\s*[:：]?\\s*\\d{5,}", Pattern.CASE_INSENSITIVE);
    private static final Pattern URL = Pattern.compile("(https?://|www\\.)", Pattern.CASE_INSENSITIVE);

    /** 疑似广告的常见说法 */
    private static final List<String> AD_WORDS = List.of(
            "代购", "刷单", "返利", "最低价", "全网最低", "包过", "代写", "代考", "加我私聊", "扫码");

    private final List<String> sensitiveWords;

    /**
     * 是否硬拦。默认关（观察期）：只提示不拒绝。
     * 打开后命中词表直接拒绝发布（3001），所以它和申诉通道是一对 ——
     * 能误判就必须能申辩，否则别开。
     */
    private final boolean blockEnabled;

    public SensitiveWordFilter(@Value("${campus.sensitive-words:}") String csv,
                               @Value("${campus.sensitive-words-block:false}") boolean blockEnabled) {
        List<String> configured = csv == null ? List.of() : Arrays.stream(csv.split("[,，]"))
                .map(String::trim).filter(s -> !s.isEmpty()).toList();
        this.sensitiveWords = configured.isEmpty() ? DEFAULT_WORDS : configured;
        this.blockEnabled = blockEnabled;
        log.info("敏感词表 {} 条，硬拦：{}", sensitiveWords.size(), blockEnabled ? "开" : "关（只提示）");
    }

    /**
     * 发布前的硬检查。只有 blockEnabled 打开时才会拒绝。
     * 抛 3001（内容不合规）而不是 1001 —— 前者是「内容有问题」，后者是「参数填错了」。
     */
    public void assertClean(String title, String content) {
        if (!blockEnabled) {
            return;
        }
        List<String> hits = hit((title == null ? "" : title) + "\n" + (content == null ? "" : content));
        if (!hits.isEmpty()) {
            throw com.campus.bang.common.BizException.of(3001,
                    "内容里有「" + String.join("、", hits) + "」，这类内容不能发");
        }
    }

    public boolean blocking() {
        return blockEnabled;
    }

    /** 命中的敏感词，给日志与后台看 */
    public List<String> hit(String text) {
        List<String> hits = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return hits;
        }
        for (String w : sensitiveWords) {
            if (text.contains(w)) {
                hits.add(w);
            }
        }
        return hits;
    }

    /**
     * 发布前提示。返回 [{code, text}]，前端按顺序显示。
     * code 用于前端做图标/颜色，text 是给人看的一句话。
     */
    public List<Map<String, String>> hints(String title, String content) {
        String text = (title == null ? "" : title) + "\n" + (content == null ? "" : content);
        List<Map<String, String>> out = new ArrayList<>();

        if (PHONE.matcher(text).find() || WECHAT.matcher(text).find() || QQ.matcher(text).find()) {
            out.add(hint("contact", "正文里有联系方式。发出去谁都能看到，想私下给可以发「临时联系方式」"));
        }
        if (URL.matcher(text).find()) {
            out.add(hint("link", "正文里有外部链接，看着像引流，可能被举报"));
        }
        if (content != null && content.trim().length() < 10) {
            out.add(hint("short", "写得太短了。说清楚是什么、多少钱、在哪，别人才好判断"));
        }
        for (String w : AD_WORDS) {
            if (text.contains(w)) {
                out.add(hint("ad", "出现「" + w + "」这类说法，容易被当成广告"));
                break;
            }
        }
        List<String> hits = hit(text);
        if (!hits.isEmpty()) {
            out.add(hint("sensitive", "出现「" + String.join("、", hits) + "」，这类内容可能违规"));
        }
        return out;
    }

    private static Map<String, String> hint(String code, String text) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("code", code);
        m.put("text", text);
        return m;
    }

    int wordCount() {
        return sensitiveWords.size();
    }
}

package com.campus.bang.guard;

import com.campus.bang.common.BizException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SensitiveWordFilterTest {

    private final SensitiveWordFilter filter = new SensitiveWordFilter("代写,刷单,网贷", false);

    private static boolean has(List<Map<String, String>> hints, String code) {
        return hints.stream().anyMatch(h -> code.equals(h.get("code")));
    }

    @Test
    void flagsExposedPhoneNumber() {
        assertTrue(has(filter.hints("出教材", "有意加 13800138000"), "contact"));
    }

    @Test
    void flagsWechatAndQqButNotOrdinaryText() {
        assertTrue(has(filter.hints("出教材", "微信 abc12345 详聊"), "contact"));
        assertTrue(has(filter.hints("出教材", "QQ:12345678"), "contact"));
        assertFalse(has(filter.hints("出教材", "九成新，北区自取"), "contact"));
    }

    @Test
    void flagsExternalLinks() {
        assertTrue(has(filter.hints("出教材", "详情见 https://example.com/x"), "link"));
    }

    @Test
    void flagsTooShortContent() {
        assertTrue(has(filter.hints("出书", "便宜"), "short"));
        assertFalse(has(filter.hints("出书", "九成新，北区宿舍楼下自取，20 元"), "short"));
    }

    @Test
    void flagsAdPhrasesAndSensitiveWords() {
        assertTrue(has(filter.hints("出教材", "全网最低，包过"), "ad"));
        assertTrue(has(filter.hints("兼职", "招刷单人员"), "sensitive"));
    }

    @Test
    void hitReturnsOnlyConfiguredWords() {
        assertEquals(List.of("刷单"), filter.hit("招刷单人员"));
        assertTrue(filter.hit("正常内容").isEmpty());
        assertEquals(3, filter.wordCount());
    }

    @Test
    void emptyConfigFallsBackToBuiltInWordsInsteadOfSilentlyDisabling() {
        // 配置读不到时如果退化成空表，等于静默关掉内容检查 —— 空表不是安全默认值
        SensitiveWordFilter empty = new SensitiveWordFilter("", false);
        assertTrue(empty.wordCount() > 0, "空配置应退回内置词表，而不是 0 条");
        assertTrue(has(empty.hints("标题", "招刷单人员"), "sensitive"), "内置词表应能命中");
    }

    @Test
    void delimiterOnlyConfigUsesTheBuiltInWords() {
        SensitiveWordFilter filter = new SensitiveWordFilter(" ,， , ", true);
        assertEquals(3001, assertThrows(BizException.class,
                () -> filter.assertClean("兼职", "招刷单人员")).getCode());
        assertDoesNotThrow(() -> filter.assertClean("教材", "校内自取"));
    }

    @Test
    void blockingIsOffByDefaultSoNormalContentPasses() {
        // 默认观察期：只提示不拒绝
        assertFalse(filter.blocking());
        assertDoesNotThrow(() -> filter.assertClean("出教材", "招刷单人员"));
    }

    @Test
    void blockingRejectsHitWordsWithItsOwnCode() {
        SensitiveWordFilter blocking = new SensitiveWordFilter("刷单,网贷", true);
        assertTrue(blocking.blocking());
        var e = assertThrows(com.campus.bang.common.BizException.class,
                () -> blocking.assertClean("兼职", "招刷单人员"));
        assertEquals(3001, e.getCode());
        assertTrue(e.getMessage().contains("刷单"));
        // 干净内容照样放行
        assertDoesNotThrow(() -> blocking.assertClean("出教材", "九成新，北区自取"));
    }

    @Test
    void hintsNeverReject() {
        // 只提示不拒绝：方法没有返回值能拒绝，也不抛异常
        assertDoesNotThrow(() -> filter.hints("标题", "代写 13800138000 http://x"));
    }

    @Test
    void limitAndFrequencyErrorsCarryTheirOwnCodes() {
        MemoryRateLimiter limiter = new MemoryRateLimiter();
        limiter.check("k", 1, 60);
        BizException e = assertThrows(BizException.class, () -> limiter.check("k", 1, 60));
        assertEquals(3002, e.getCode());
        assertTrue(e.getMessage().contains("秒"));
    }
}

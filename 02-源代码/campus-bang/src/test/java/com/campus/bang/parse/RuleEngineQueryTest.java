package com.campus.bang.parse;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * P3 查询解析：把「南区 30 以内」拆成检索条件。
 * 重点是**不猜**：拆不出来的条件宁可不给，给错条件会把结果筛空。
 */
class RuleEngineQueryTest {

    @Test
    void extractsPriceCeilingAndLocation() {
        RuleEngine.Query q = RuleEngine.parseQuery("南区 30 以内");
        assertEquals(30.0, q.maxPrice);
        assertEquals("南区", q.location);
        assertNull(q.keyword, "只剩地点与价格时不该留关键词");
        assertNull(q.board, "没命中板块关键词就不该猜板块");
    }

    @Test
    void extractsKeywordAfterStrippingPricePhrase() {
        RuleEngine.Query q = RuleEngine.parseQuery("30元以下的教材");
        assertEquals(30.0, q.maxPrice);
        assertEquals("教材", q.keyword);
    }

    @Test
    void acceptsSeveralPriceWordings() {
        assertEquals(50.0, RuleEngine.parseQuery("不超过 50 的二手书").maxPrice);
        assertEquals(20.0, RuleEngine.parseQuery("20块以内").maxPrice);
        assertEquals(15.0, RuleEngine.parseQuery("低于15元").maxPrice);
    }

    @Test
    void detectsBoardOnlyWhenKeywordActuallyMatches() {
        RuleEngine.Query q = RuleEngine.parseQuery("北区 出教材 20 元以内");
        assertEquals("trade", q.board);
        assertEquals(20.0, q.maxPrice);
        assertEquals("北区", q.location);
    }

    @Test
    void plainQueryStaysPlain() {
        RuleEngine.Query q = RuleEngine.parseQuery("数据结构");
        assertNull(q.maxPrice);
        assertNull(q.location);
        assertEquals("数据结构", q.keyword);
    }

    @Test
    void blankInputGivesEmptyConditions() {
        RuleEngine.Query q = RuleEngine.parseQuery("   ");
        assertNull(q.keyword);
        assertNull(q.maxPrice);
        assertNull(q.location);
        assertNull(q.board);
    }

    @Test
    void doesNotSwallowPriceWithoutCeilingWord() {
        // 「20 元」是售价不是上限，不该当成价格筛选
        RuleEngine.Query q = RuleEngine.parseQuery("出教材 20 元");
        assertNull(q.maxPrice);
    }
}

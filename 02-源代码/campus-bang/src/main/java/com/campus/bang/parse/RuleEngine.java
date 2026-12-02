package com.campus.bang.parse;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 本地规则解析引擎。不接任何模型，纯正则 + 词表。
 *
 * 产品里它干三件事：
 * 1. 猜板块（用户没选或选错时给个建议）
 * 2. 抽槽位（价格、版次、时间、地点、物品），写进 b_post.parsed_tags
 * 3. 生成一句人话摘要，列表里直接显示
 *
 * 为什么不用模型：本地部署要显卡，云调用要钱，课程场景两条都不成立。
 */
public final class RuleEngine {

    private RuleEngine() {
    }

    /** 一条规则：名字 + 正则 + 取值方式 */
    private record Rule(String name, Pattern pattern, int group) {
    }

    private static final List<Rule> RULES = List.of(
            new Rule("price", Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(?:元|块钱|块|RMB|rmb)"), 1),
            new Rule("version", Pattern.compile("第\\s*([一二三四五六七八九十\\d]+)\\s*版"), 1),
            new Rule("place", Pattern.compile("(图书馆|体育馆|食堂|教学楼|宿舍楼?|操场|快递点|北区|南区|东区|西区|东门|西门|南门|北门)"), 1),
            new Rule("time", Pattern.compile("((?:今天|明天|后天|本周|下周)?\\s*(?:周|星期)[一二三四五六日天]\\s*(?:上午|下午|晚上|中午)?\\s*(?:\\d{1,2}[:：]\\d{2})?)"), 1),
            new Rule("item", Pattern.compile("(校园卡|一卡通|学生卡|钥匙|钱包|雨伞|身份证|耳机|水杯|充电宝|教材|课本)"), 1),
            new Rule("condition", Pattern.compile("(全新|未拆封|九成新|八成新|七成新|有笔记|无笔记|有划线)"), 1)
    );

    /** 板块猜测，顺序即优先级 */
    private static final List<Map.Entry<String, Pattern>> BOARDS = List.of(
            Map.entry("lost", Pattern.compile("丢|捡到|捡了|失物|认领|校园卡|一卡通|钥匙|钱包|雨伞")),
            Map.entry("team", Pattern.compile("组队|缺人|差一个|一起|约球|报名|开黑|搭子|拼车")),
            Map.entry("course", Pattern.compile("课|老师|考试|作业|绩点|选课|学分|论文|复习")),
            Map.entry("news", Pattern.compile("通知|公告|发布|安排|提醒|紧急")),
            Map.entry("trade", Pattern.compile("出|卖|收|求购|转让|二手|价格|元|块|全新|成新"))
    );

    public static final class Result {
        public String board;
        public Map<String, Object> slots = new LinkedHashMap<>();
        public List<String> hits = new ArrayList<>();
        public String summary;

        public int hitCount() {
            return slots.size();
        }
    }

    public static Result extract(String title, String content) {
        String text = (title == null ? "" : title) + " " + (content == null ? "" : content);
        Result r = new Result();

        for (Rule rule : RULES) {
            Matcher m = rule.pattern().matcher(text);
            if (m.find()) {
                String v = m.group(rule.group()).trim();
                if (v.isEmpty() || r.slots.containsKey(rule.name())) {
                    continue;
                }
                if ("price".equals(rule.name())) {
                    r.slots.put("price", Double.parseDouble(v));
                } else {
                    r.slots.put(rule.name(), v);
                }
                r.hits.add(rule.name());
            }
        }

        for (Map.Entry<String, Pattern> e : BOARDS) {
            if (e.getValue().matcher(text).find()) {
                r.board = e.getKey();
                break;
            }
        }
        if (r.board == null) {
            r.board = "trade";
        }

        r.summary = buildSummary(r);
        return r;
    }

    private static String buildSummary(Result r) {
        List<String> parts = new ArrayList<>();
        if (r.slots.get("item") != null) {
            parts.add(String.valueOf(r.slots.get("item")));
        }
        if (r.slots.get("version") != null) {
            parts.add("第" + r.slots.get("version") + "版");
        }
        if (r.slots.get("condition") != null) {
            parts.add(String.valueOf(r.slots.get("condition")));
        }
        if (r.slots.get("price") != null) {
            double p = (double) r.slots.get("price");
            parts.add(p == Math.floor(p) ? ((long) p) + " 元" : p + " 元");
        }
        if (r.slots.get("place") != null) {
            parts.add(String.valueOf(r.slots.get("place")));
        }
        if (r.slots.get("time") != null) {
            parts.add(String.valueOf(r.slots.get("time")));
        }
        return String.join(" · ", parts);
    }

    /* ---------------- P3 查询解析 ---------------- */

    /** 「30 以内」「30 元以下」「不超过 30」「最多 50 块」 */
    private static final Pattern MAX_PRICE = Pattern.compile(
            "(?:不超过|低于|小于|最多)?\\s*(\\d+(?:\\.\\d+)?)\\s*(?:元|块|块钱)?\\s*(?:以内|以下|之内|内)");
    private static final Pattern MAX_PRICE_2 = Pattern.compile(
            "(?:不超过|低于|小于|最多)\\s*(\\d+(?:\\.\\d+)?)\\s*(?:元|块|块钱)?");

    /**
     * 把一句自然语言拆成检索条件。
     *
     * 能做到：价格上限、地点、板块、剩余关键词。
     * 做不到：否定（「不要北区的」）、多个条件组合的优先级、模糊表达（「便宜点」）。
     * 做不到的部分不猜 —— 宁可少给一个条件，也不要给错条件。
     */
    public static Query parseQuery(String q) {
        Query out = new Query();
        if (q == null || q.isBlank()) {
            return out;
        }
        String rest = q.trim();

        Matcher m = MAX_PRICE.matcher(rest);
        if (!m.find()) {
            m = MAX_PRICE_2.matcher(rest);
            if (!m.find()) {
                m = null;
            }
        }
        if (m != null) {
            try {
                out.maxPrice = Double.parseDouble(m.group(1));
                rest = (rest.substring(0, m.start()) + " " + rest.substring(m.end())).trim();
            } catch (NumberFormatException ignore) {
                // 解析不出来就只当没这个条件
            }
        }

        Matcher p = RULES.get(2).pattern().matcher(rest);
        if (p.find()) {
            out.location = p.group(1);
            rest = (rest.substring(0, p.start()) + " " + rest.substring(p.end())).trim();
        }

        // 板块只在真的命中关键词时才给，不像发帖那样兜底成 trade ——
        // 搜索场景里「猜错板块」比「不猜」更糟，会直接把结果筛空
        for (Map.Entry<String, Pattern> e : BOARDS) {
            if (e.getValue().matcher(rest).find()) {
                out.board = e.getKey();
                break;
            }
        }
        out.slots = extract(rest, "").slots;

        String keyword = rest.replaceAll("\\s+", " ").trim();
        // 只剩「元」「块」这种量词残片时清掉，避免搜不到东西
        keyword = keyword.replaceAll("(元|块|块钱)$", "").trim();
        keyword = keyword.replaceAll("^[的了求收要有没吗呢吧啊，。\\s]+", "")
                .replaceAll("[的了求收要有没吗呢吧啊，。\\s]+$", "").trim();
        out.keyword = keyword.isEmpty() ? null : keyword;
        return out;
    }

    /** 查询解析结果。字段名与接口出参一致。 */
    public static final class Query {
        public String keyword;
        public Double maxPrice;
        public String location;
        public String board;
        public Map<String, Object> slots = new LinkedHashMap<>();
    }
}

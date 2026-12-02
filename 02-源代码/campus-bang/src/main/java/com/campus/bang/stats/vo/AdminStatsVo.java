package com.campus.bang.stats.vo;

import com.campus.bang.report.Report;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 管理员看板。回答的是「系统哪里在空转」，不是「给我一张明细报表」。
 */
@Data
public class AdminStatsVo {

    /** 统计窗口天数：7 或 30 */
    private int rangeDays;

    /** 更新于 hh:mm */
    private String updatedAt;

    private List<Card> cards;
    private List<TrendPoint> trend;
    private List<FunnelStep> funnel;
    private List<BoardHealth> boards;
    private List<HeatCell> heatmap;

    /** 超 48 小时无回应的进行中帖子 */
    private List<Map<String, Object>> staleNoReply;

    /** 待处理举报，直接嵌在待办队列里 */
    private List<Report> pendingReports;

    @Data
    public static class Card {
        private String key;
        private String label;
        private long value;
        /** 环比昨日，百分比；昨日为 0 时给 null，避免出现「+∞%」 */
        private Double delta;
        private String hint;

        public Card(String key, String label, long value, Double delta, String hint) {
            this.key = key;
            this.label = label;
            this.value = value;
            this.delta = delta;
            this.hint = hint;
        }
    }

    @Data
    public static class TrendPoint {
        private String date;
        private long posts;
        private long done;
        private long active;

        public TrendPoint(String date, long posts, long done, long active) {
            this.date = date;
            this.posts = posts;
            this.done = done;
            this.active = active;
        }
    }

    @Data
    public static class FunnelStep {
        private String key;
        private String label;
        private long value;
        /** 相对第一步的留存率 0—1 */
        private double rate;

        public FunnelStep(String key, String label, long value, double rate) {
            this.key = key;
            this.label = label;
            this.value = value;
            this.rate = rate;
        }
    }

    @Data
    public static class BoardHealth {
        private String board;
        private long total;
        private long done;
        private double doneRate;
        private double avgHours;
    }

    @Data
    public static class HeatCell {
        /** 1 周一 … 7 周日 */
        private int dow;
        private int hour;
        private long count;
    }
}

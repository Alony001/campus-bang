package com.campus.bang.stats.vo;

import lombok.Data;

import java.util.List;

/**
 * 作者面板。四个数字卡 + 办结率 + 活跃日历 + 单帖表现。
 * 每张图只回答一个问题，凑数的图不放 —— 见《产品蓝图》D7 三条设计原则。
 */
@Data
public class AuthorStatsVo {

    private List<Card> cards;

    /** 办结率 0—1，分母不含已撤回 */
    private double doneRate;

    /** 平均首条回应时长（小时） */
    private double avgResponseHours;

    /** 近 90 天活跃日历，只含有数据的日子 */
    private List<DayCount> calendar;

    private List<TopPost> topPosts;

    /** 更新于 hh:mm。缓存是为了性能，不标时间才是糊弄 */
    private String updatedAt;

    @Data
    public static class Card {
        private String key;
        private String label;
        private long value;
        private String hint;

        public Card(String key, String label, long value, String hint) {
            this.key = key;
            this.label = label;
            this.value = value;
            this.hint = hint;
        }
    }

    @Data
    public static class DayCount {
        private String date;
        private long count;

        public DayCount(String date, long count) {
            this.date = date;
            this.count = count;
        }
    }

    @Data
    public static class TopPost {
        private long id;
        private String title;
        private short status;
        private long viewCount;
        private long commentCount;
        private long score;

        public TopPost(long id, String title, short status, long viewCount, long commentCount, long score) {
            this.id = id;
            this.title = title;
            this.status = status;
            this.viewCount = viewCount;
            this.commentCount = commentCount;
            this.score = score;
        }
    }
}

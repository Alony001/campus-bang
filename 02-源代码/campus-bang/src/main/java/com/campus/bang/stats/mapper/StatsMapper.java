package com.campus.bang.stats.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campus.bang.stats.StatDaily;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 统计查询。
 *
 * 全部实时聚合，不做预生成的静态图；只有跨 30 天的趋势才读 stat_daily 快照。
 * 日期区间用 Java 侧算好的 LocalDate 传进来，不在 SQL 里写 current_date - #{days} ——
 * PostgreSQL 对「date - 字符串参数」的类型推断会报错，踩过一次。
 */
@Mapper
public interface StatsMapper extends BaseMapper<StatDaily> {

    // ---------------- 作者面板 ----------------

    @Select("""
            select count(*)                                             as "postTotal",
                   coalesce(sum(case when status = 2 then 1 else 0 end), 0) as "doneTotal",
                   coalesce(sum(view_count), 0)                         as "viewTotal",
                   coalesce(sum(comment_count), 0)                      as "commentTotal",
                   coalesce(sum(favorite_count), 0)                     as "favoriteTotal"
              from b_post
             where is_deleted = 0 and user_id = #{uid}
            """)
    Map<String, Object> authorTotals(@Param("uid") Long uid);

    /**
     * 首条回应时长（小时），取中位数不取均值。
     * 一条「发了三个月才有人回」的帖子能把均值拉到几十小时，中位数不会。
     */
    @Select("""
            select coalesce(percentile_cont(0.5) within group (
                       order by (extract(epoch from (c.first_at - p.create_time)) / 3600)::float8), 0)::float8 as "avgHours"
              from b_post p
              join (select post_id, min(create_time) as first_at
                      from b_comment where is_deleted = 0 group by post_id) c
                on c.post_id = p.id
             where p.is_deleted = 0 and p.user_id = #{uid}
            """)
    Double authorAvgResponseHours(@Param("uid") Long uid);

    @Select("select count(*) from b_im_message where sender_id = #{uid}")
    Long authorMessageCount(@Param("uid") Long uid);

    /** 近 N 天我发帖 + 我评论的日分布，用于活跃日历 */
    @Select("""
            select to_char(t.d, 'YYYY-MM-DD') as "date", count(*) as "count"
              from (select create_time::date as d from b_post
                     where is_deleted = 0 and user_id = #{uid} and create_time >= #{from}
                    union all
                    select create_time::date as d from b_comment
                     where is_deleted = 0 and user_id = #{uid} and create_time >= #{from}) t
             group by t.d
             order by t.d
            """)
    List<Map<String, Object>> authorCalendar(@Param("uid") Long uid, @Param("from") LocalDate from);

    /** 单帖表现：浏览量 + 评论权重 3，回答「哪条最受关注」 */
    @Select("""
            select id, title, status,
                   view_count    as "viewCount",
                   comment_count as "commentCount",
                   (view_count + comment_count * 3) as "score"
              from b_post
             where is_deleted = 0 and user_id = #{uid}
             order by (view_count + comment_count * 3) desc, create_time desc
             limit #{limit}
            """)
    List<Map<String, Object>> authorTopPosts(@Param("uid") Long uid, @Param("limit") int limit);

    // ---------------- 学生工作台 ----------------

    @Select("""
            select coalesce(sum(case when status = 1 then 1 else 0 end), 0) as "live",
                   coalesce(sum(case when status = 2 then 1 else 0 end), 0) as "done",
                   coalesce(sum(case when status = 4 then 1 else 0 end), 0) as "expired",
                   coalesce(sum(case when status = 3 then 1 else 0 end), 0) as "withdrawn",
                   coalesce(sum(case when status = 1 and create_time < now() - interval '7 days'
                                     then 1 else 0 end), 0) as "stale",
                   count(*)                                                as "total"
              from b_post
             where is_deleted = 0 and user_id = #{uid}
            """)
    Map<String, Object> workbenchPosts(@Param("uid") Long uid);

    /** 别人发给我、我还没读的私信数 */
    @Select("""
            select count(*)
              from b_im_message m
              join b_im_conversation c on c.id = m.conversation_id
             where m.is_read = 0 and m.sender_id <> #{uid}
               and (c.user_a_id = #{uid} or c.user_b_id = #{uid})
            """)
    Long unreadMessages(@Param("uid") Long uid);

    /** 我评论过的帖子里，别人在我之后又回复的数量（近 7 天） */
    @Select("""
            select count(*)
              from b_comment r
              join b_comment mine on mine.id = r.parent_id
             where r.is_deleted = 0 and mine.is_deleted = 0
               and mine.user_id = #{uid} and r.user_id <> #{uid}
               and r.create_time >= #{from}
            """)
    Long repliesToMyComments(@Param("uid") Long uid, @Param("from") LocalDate from);

    /** 我因举报被处置的次数，信用档案里展示 */
    @Select("""
            select count(*)
              from b_report r
             where r.is_deleted = 0 and r.status = 1 and r.action_taken > 0
               and ((r.target_type = 'post'
                     and r.target_id in (select id from b_post where user_id = #{uid}))
                 or (r.target_type = 'comment'
                     and r.target_id in (select id from b_comment where user_id = #{uid}))
                 or (r.target_type = 'user' and r.target_id = #{uid}))
            """)
    Long reportedTimes(@Param("uid") Long uid);

    // ---------------- 管理员看板 ----------------

    /** 任意时间窗内的核心计数，今天与昨天各调一次就能算环比 */
    @Select("""
            select
              (select count(*) from b_post
                where is_deleted = 0 and create_time >= #{from} and create_time < #{to}) as "posts",
              (select count(*) from b_post
                where is_deleted = 0 and status = 2
                  and closed_at >= #{from} and closed_at < #{to}) as "done",
              (select count(*) from b_comment
                where is_deleted = 0 and create_time >= #{from} and create_time < #{to}) as "comments",
              (select count(*) from b_im_message
                where create_time >= #{from} and create_time < #{to}) as "messages",
              (select count(*) from sys_user
                where is_deleted = 0 and create_time >= #{from} and create_time < #{to}) as "newUsers",
              (select count(distinct uid) from (
                 select user_id as uid from b_post
                  where is_deleted = 0 and create_time >= #{from} and create_time < #{to}
                 union all
                 select user_id as uid from b_comment
                  where is_deleted = 0 and create_time >= #{from} and create_time < #{to}
               ) t) as "activeUsers"
            """)
    Map<String, Object> windowCounters(@Param("from") java.time.LocalDateTime from,
                                       @Param("to") java.time.LocalDateTime to);

    /** 转化漏斗：发帖 → 被评论 → 被私信 → 办结 */
    @Select("""
            select
              (select count(*) from b_post where is_deleted = 0) as "posts",
              (select count(*) from b_post p where p.is_deleted = 0
                 and exists (select 1 from b_comment c where c.post_id = p.id and c.is_deleted = 0)) as "commented",
              (select count(distinct post_id) from b_im_conversation where post_id is not null) as "contacted",
              (select count(*) from b_post where is_deleted = 0 and status = 2) as "done"
            """)
    Map<String, Object> funnel();

    /** 板块健康度：量、办结率、首条回应时长中位数 */
    @Select("""
            select p.board_code as "board",
                   count(*)     as "total",
                   coalesce(sum(case when p.status = 2 then 1 else 0 end), 0) as "done",
                   coalesce(percentile_cont(0.5) within group (
                       order by (extract(epoch from (c.first_at - p.create_time)) / 3600)::float8), 0)::float8 as "avgHours"
              from b_post p
              left join (select post_id, min(create_time) as first_at
                           from b_comment where is_deleted = 0 group by post_id) c
                on c.post_id = p.id
             where p.is_deleted = 0
             group by p.board_code
             order by count(*) desc
            """)
    List<Map<String, Object>> boardHealth();

    /** 活跃分布：周 × 小时，近 N 天。isodow 是 1=周一 … 7=周日 */
    @Select("""
            select extract(isodow from t.ts)::int as "dow",
                   extract(hour from t.ts)::int   as "hour",
                   count(*)                       as "count"
              from (select create_time as ts from b_post
                     where is_deleted = 0 and create_time >= #{from}
                    union all
                    select create_time as ts from b_comment
                     where is_deleted = 0 and create_time >= #{from}) t
             group by 1, 2
             order by 1, 2
            """)
    List<Map<String, Object>> heatmap(@Param("from") LocalDate from);

    /** 待办队列：超过 48 小时没有任何回应的进行中帖子 */
    @Select("""
            select id, title, board_code as "boardCode", create_time as "createTime",
                   view_count as "viewCount"
              from b_post
             where is_deleted = 0 and status = 1 and comment_count = 0
               and create_time < now() - interval '48 hours'
             order by create_time
             limit #{limit}
            """)
    List<Map<String, Object>> staleNoReply(@Param("limit") int limit);
}

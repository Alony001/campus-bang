package com.campus.bang.post.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campus.bang.post.Post;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface PostMapper extends BaseMapper<Post> {

    /**
     * 解析结果按 content_version 做乐观锁写回。
     *
     * 为什么带版本号：两个标签页同时编辑同一帖，先发起的解析可能后返回，
     * 把旧正文的槽位盖到新正文上。带上版本号，晚到的旧结果影响 0 行，直接丢弃。
     */
    @Update("""
            update b_post
               set parsed_tags = cast(#{json} as jsonb),
                   parsed_summary = #{summary}
             where id = #{id}
               and content_version = #{version}
            """)
    int updateParsed(@Param("id") Long id, @Param("json") String json,
                     @Param("summary") String summary, @Param("version") int version);

    /**
     * 恢复被软删除的帖子（申诉撤销原处置时用）。
     * 必须走原生 SQL：@TableLogic 会给 update 自动加上 `is_deleted = 0` 条件，
     * 那样永远改不到已删除的行。
     */
    @Update("update b_post set is_deleted = 0 where id = #{id}")
    int restoreById(@Param("id") Long id);

    /** 详情页要展示抽到的槽位，jsonb 转文本返回，前端自己解析 */
    @Select("select coalesce(parsed_tags::text, '{}') from b_post where id = #{id}")
    String selectParsedTags(@Param("id") Long id);

    /**
     * 某个板块下实际用过的分类。
     * 分类是发帖时自由填的标签，不能写死枚举，只能从数据里取。
     * 用动态 SQL 而不是 `#{board} is null`：后者在 PG 下无法推断参数类型，会报 500。
     */
    @Select("""
            <script>
            select distinct category
              from b_post
             where is_deleted = 0
               and category is not null
               and category &lt;&gt; ''
            <if test="board != null"> and board_code = #{board} </if>
             order by category
             limit 50
            </script>
            """)
    List<String> selectCategories(@Param("board") String board);
}

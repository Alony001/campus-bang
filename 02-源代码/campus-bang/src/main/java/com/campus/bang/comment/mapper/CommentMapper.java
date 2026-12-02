package com.campus.bang.comment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campus.bang.comment.Comment;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

public interface CommentMapper extends BaseMapper<Comment> {

    /**
     * 恢复被软删除的评论（申诉撤销原处置时用）。
     * 必须走原生 SQL：@TableLogic 会给 update 自动加上 `is_deleted = 0` 条件，
     * 那样永远改不到已删除的行。
     */
    @Update("update b_comment set is_deleted = 0 where id = #{id}")
    int restoreById(@Param("id") Long id);

    /** 反查评论属于哪个帖子。评论被软删除后 selectById 查不到，恢复计数时要用 */
    @Select("select post_id from b_comment where id = #{id}")
    Long selectPostId(@Param("id") Long id);
}

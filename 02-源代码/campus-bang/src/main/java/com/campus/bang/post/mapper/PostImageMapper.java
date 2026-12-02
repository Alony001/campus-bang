package com.campus.bang.post.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campus.bang.post.PostImage;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface PostImageMapper extends BaseMapper<PostImage> {

    @Select("select url from b_post_image where post_id = #{postId} order by sort, id")
    List<String> selectUrls(@Param("postId") Long postId);

    /** 整体替换：先删后插，图片没有「单独编辑」这个动作 */
    @Delete("delete from b_post_image where post_id = #{postId}")
    int deleteByPost(@Param("postId") Long postId);
}

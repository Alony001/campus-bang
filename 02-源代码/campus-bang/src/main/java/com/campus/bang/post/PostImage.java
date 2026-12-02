package com.campus.bang.post;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 帖子配图。最多三张，编辑时整体替换 —— 图片没有「单独编辑」这个动作。
 * 不继承 BaseEntity：它只有插入与整体删除，没有谁改的。
 */
@Data
@TableName("b_post_image")
public class PostImage {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long postId;
    private String url;
    private Short sort;
    private LocalDateTime createTime;
}

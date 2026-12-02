package com.campus.bang.favorite;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 收藏。取消收藏走物理删除 —— 唯一键 (user_id, post_id) 才不会被历史记录顶掉。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_favorite")
public class Favorite extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;
    private Long postId;
}

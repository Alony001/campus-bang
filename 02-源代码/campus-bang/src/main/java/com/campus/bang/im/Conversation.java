package com.campus.bang.im;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_im_conversation")
public class Conversation extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 可空：支持无帖私信 */
    private Long postId;

    /** 生成列 COALESCE(post_id, 0)，由数据库算，应用层永远不写 */
    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private Long postKey;

    /** 两个用户中 id 较小者，应用层保证 */
    private Long userAId;

    /** id 较大者 */
    private Long userBId;

    private LocalDateTime lastMessageAt;
}

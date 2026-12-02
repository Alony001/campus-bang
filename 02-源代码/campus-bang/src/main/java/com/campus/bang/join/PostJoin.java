package com.campus.bang.join;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 组队报名。一人一帖一条有效记录，取消报名是软删除 ——
 * 唯一键带 is_deleted = 0 条件，所以取消后能重新报名。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_post_join")
public class PostJoin extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long postId;
    private Long userId;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;

    /** 非数据库字段：报名人昵称 */
    @TableField(exist = false)
    private String nickName;
}

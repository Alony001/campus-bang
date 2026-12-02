package com.campus.bang.comment;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_comment")
public class Comment extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long postId;
    private Long userId;

    /** NULL 为一级评论，非空为楼中楼回复 */
    private Long parentId;

    private String content;

    /** 非数据库字段，查询时补上，前端直接显示 */
    @TableField(exist = false)
    private String nickName;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;
}

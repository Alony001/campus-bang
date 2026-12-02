package com.campus.bang.relation;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 黑名单。被拉黑的人不能给拉黑者发私信、不能关注拉黑者。
 * 不做「屏蔽他的帖子」——那是另一个功能，混在一起会让人不知道自己到底屏蔽了什么。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_user_block")
public class UserBlock extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;
    private Long blockedId;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;
}

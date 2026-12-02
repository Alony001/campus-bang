package com.campus.bang.relation;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 关注。单向，不需要对方同意。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_follow")
public class Follow extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long followerId;
    private Long followeeId;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;
}

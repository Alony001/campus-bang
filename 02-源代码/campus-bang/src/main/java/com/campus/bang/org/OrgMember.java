package com.campus.bang.org;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 组织成员。status 0 待审核 1 已通过；自由加入的组织直接写 1。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_org_member")
public class OrgMember extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long orgId;
    private Long userId;

    /** 0 成员 1 管理员（负责人） */
    private Short role;

    /** 0 待审核 1 已通过 */
    private Short status;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;
}

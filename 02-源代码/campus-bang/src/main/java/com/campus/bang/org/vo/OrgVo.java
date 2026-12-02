package com.campus.bang.org.vo;

import lombok.Data;

/** 组织列表/详情。myRole 与 myStatus 让前端决定显示「加入」还是「进圈」。 */
@Data
public class OrgVo {

    private Long id;
    private String name;
    private String orgType;
    private String orgTypeLabel;
    private String intro;
    private Long ownerId;
    private String ownerNick;

    /** 0 自由加入 1 需审核 */
    private Short joinType;
    private Integer memberCount;

    /** 我的状态：null 未加入，0 待审核，1 已通过 */
    private Short myStatus;

    /** 我的角色：0 成员 1 管理员，未加入为 null */
    private Short myRole;

    /** 待审核人数，仅负责人可见 */
    private Integer pendingCount;
}

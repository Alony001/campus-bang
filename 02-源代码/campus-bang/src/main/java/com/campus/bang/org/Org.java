package com.campus.bang.org;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 组织：班级 / 课程 / 社团。
 *
 * 刻意做小：一个名字、一个类型、一个负责人、一个加入方式。
 * 不做组织架构、角色体系、审批流 —— 那是 OA，不是校园事务板。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_org")
public class Org extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;

    /** class 班级 course 课程 club 社团 */
    private String orgType;

    private String intro;
    private Long ownerId;

    /** 0 自由加入 1 需审核 */
    private Short joinType;

    /** 已通过成员数，写时更新 */
    private Integer memberCount;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;
}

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
 * 通讯录好友。一行代表一次「申请」：user_id 发起，contact_id 接收。
 * status：0 待通过 1 已通过 2 已拒绝。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_contact")
public class Contact extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;
    private Long contactId;

    /** 备注，只对发起方可见 */
    private String remark;

    /** 0 待通过 1 已通过 2 已拒绝 */
    private Short status;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;
}

package com.campus.bang.relation.vo;

import lombok.Data;

import java.time.LocalDateTime;

/** 通讯录条目。方向：out 我申请的，in 对方申请我的。 */
@Data
public class ContactVo {

    private Long id;
    private Long peerId;
    private String peerNick;
    private String peerAvatar;

    /** 备注，只有发起方能改 */
    private String remark;

    /** 0 待通过 1 已通过 2 已拒绝 */
    private Short status;

    /** out / in */
    private String direction;

    private LocalDateTime createTime;
}

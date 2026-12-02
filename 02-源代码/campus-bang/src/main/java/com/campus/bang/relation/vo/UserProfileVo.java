package com.campus.bang.relation.vo;

import lombok.Data;

/** 个人主页。只给公开信息，不返回邮箱与学号。 */
@Data
public class UserProfileVo {

    private Long userId;
    private String nickName;
    private String avatar;
    private String campusDept;
    private Short grade;
    private String bio;

    /** 办结数：主页上「靠不靠谱」的唯一数字 */
    private long doneCount;

    private long followingCount;
    private long followerCount;

    /** 我是否关注了他 */
    private boolean following;

    /** 我是否拉黑了他 / 他是否拉黑了我 */
    private boolean blocked;
    private boolean blockedBy;

    /** 通讯录状态：null 没关系，0 我已申请待通过，1 已是好友，2 他申请我待通过 */
    private Short contactStatus;

    /** 是不是我自己 */
    private boolean self;
}

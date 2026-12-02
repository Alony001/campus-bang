package com.campus.bang.im.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class MessageVo {

    private Long id;
    private Long senderId;
    private String senderNick;
    private String content;

    /** 1 文本 2 临时联系方式 */
    private Short type;

    /** 是否已过期（类型 2 且超过 expire_at） */
    private boolean expired;

    private LocalDateTime createTime;

    /** 是不是我发的，前端用来决定气泡方向 */
    private boolean mine;
}

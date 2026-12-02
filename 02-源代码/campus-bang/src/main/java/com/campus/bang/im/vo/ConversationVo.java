package com.campus.bang.im.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ConversationVo {

    private Long id;
    private Long postId;
    private String postTitle;

    private Long peerId;
    private String peerNick;

    private String lastContent;
    private LocalDateTime lastTime;
    private int unread;
}

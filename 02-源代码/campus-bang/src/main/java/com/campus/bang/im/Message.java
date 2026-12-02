package com.campus.bang.im;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_im_message")
public class Message extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long conversationId;
    private Long senderId;
    private String content;

    /** 1 文本 2 临时联系方式 */
    private Short type;

    /** 类型 2 专用，到期后正文不再返回 */
    private LocalDateTime expireAt;

    private Short isRead;
}

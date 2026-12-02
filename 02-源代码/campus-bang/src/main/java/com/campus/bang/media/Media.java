package com.campus.bang.media;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 上传文件登记。一行对应磁盘上的一个文件，读取时按 visibility 判定。
 *
 * 为什么不靠「文件名猜不到」：UUID 只让 URL 难猜，挡不住链接被转发、被截图、
 * 被日志带出去。权限要能随帖子状态变化，就必须在服务端判定。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_media")
public class Media extends BaseEntity {

    public static final short OWNER_ONLY = 0;
    public static final short PUBLIC = 1;
    public static final short ORG_ONLY = 2;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 对外路径，形如 /upload/202612/xxx.png */
    private String path;

    /** 上传者。广告素材可为空（系统投放） */
    private Long ownerId;

    /** 绑定到的帖子；未绑定说明还没发布 */
    private Long postId;

    /** 圈内帖所属组织，冗余一份，判定时少一次 join */
    private Long orgId;

    /** 0 仅上传者 1 公开 2 圈内 */
    private Short visibility;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;
}

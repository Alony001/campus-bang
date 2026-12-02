package com.campus.bang.post;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.campus.bang.common.BaseEntity;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("b_post")
public class Post extends BaseEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** lost / trade / team / course / news */
    private String boardCode;

    /** 板块内分类，取值随 boardCode 变化 */
    private String category;

    private String title;
    private String content;
    private String coverImage;

    /** 1 进行中 2 已办结 3 已撤回 4 已过期 */
    private Short status;

    private LocalDateTime deadline;
    private Short capacity;
    private Short joinedCount;
    private Integer viewCount;
    private Integer commentCount;
    private Integer favoriteCount;
    private String parsedSummary;

    /** 正文版本号，每次编辑 +1；解析结果按它做乐观锁写回 */
    private Integer contentVersion;

    /** 圈内帖所属组织；为空是公共帖，圈内帖不进广场与搜索 */
    private Long orgId;

    /** 进入终态的时间 */
    private LocalDateTime closedAt;

    /** 非数据库字段，查询时补上作者昵称 */
    @TableField(exist = false)
    private String nickName;

    /** 非数据库字段，详情页用：parsed_tags 的 JSON 文本，由 Mapper 单独查 */
    @TableField(exist = false)
    private String parsedTags;

    /** 非数据库字段：配图（最多三张），详情页填充 */
    @TableField(exist = false)
    private java.util.List<String> images;

    @JsonIgnore
    @TableLogic
    private Short isDeleted;
}

package com.campus.bang.parse;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 解析日志。只写不改，所以没有 update_* 字段，也不继承 BaseEntity。
 * output_json 是 jsonb，实体里不映射，由 Mapper 用 cast 写入。
 */
@Data
@TableName("b_parse_log")
public class ParseLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;
    private String taskType;
    private String refType;
    private Long refId;
    private String inputHash;
    private String ruleHit;
    private Short hitCount;
    private Integer latencyMs;
    private Short status;

    private LocalDateTime createTime;
}

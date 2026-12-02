package com.campus.bang.guard;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 限流计数（DB 后端）。一行 = 一个 key 在一个固定窗口内的命中次数。
 * 固定窗口而不是滑动窗口：一条 SQL 就能原子累加，不需要存每一次请求。
 */
@Data
@TableName("sys_rate_limit")
public class RateLimitHit {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String limitKey;
    private Long windowStart;
    private Integer hitCount;
}

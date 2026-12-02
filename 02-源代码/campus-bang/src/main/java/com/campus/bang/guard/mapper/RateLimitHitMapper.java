package com.campus.bang.guard.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campus.bang.guard.RateLimitHit;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface RateLimitHitMapper extends BaseMapper<RateLimitHit> {

    /**
     * 原子累加并返回新值。一条语句完成「有则 +1、无则插入」，
     * 并发下也不会丢计数 —— 这是 DB 限流能跨实例的前提。
     */
    @Select("""
            insert into sys_rate_limit (limit_key, window_start, hit_count)
            values (#{key}, #{window}, 1)
            on conflict (limit_key, window_start)
            do update set hit_count = sys_rate_limit.hit_count + 1
            returning hit_count
            """)
    Integer bump(@Param("key") String key, @Param("window") long window);
}

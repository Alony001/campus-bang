package com.campus.bang.parse.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.campus.bang.parse.ParseLog;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

public interface ParseLogMapper extends BaseMapper<ParseLog> {

    /**
     * output_json 是 jsonb，JDBC 直接塞字符串会类型不匹配，这里显式 cast。
     */
    @Insert("""
            insert into b_parse_log
              (user_id, task_type, ref_type, ref_id, input_hash, rule_hit,
               hit_count, output_json, latency_ms, status, create_time)
            values
              (#{userId}, #{taskType}, #{refType}, #{refId}, #{inputHash}, #{ruleHit},
               #{hitCount}, cast(#{outputJson} as jsonb), #{latencyMs}, #{status}, now())
            """)
    int insertLog(@Param("userId") Long userId,
                  @Param("taskType") String taskType,
                  @Param("refType") String refType,
                  @Param("refId") Long refId,
                  @Param("inputHash") String inputHash,
                  @Param("ruleHit") String ruleHit,
                  @Param("hitCount") int hitCount,
                  @Param("outputJson") String outputJson,
                  @Param("latencyMs") int latencyMs,
                  @Param("status") int status);
}

package com.campus.bang.stats;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * 每天 00:10 把「昨天」的计数写进 stat_daily。
 *
 * 为什么不在 00:00 跑：零点那一刻还在写库的请求会被切成两天，
 * 留 10 分钟缓冲，让 23:59 的帖子落在正确的日期里。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StatsSnapshotJob {

    private final StatsService statsService;

    @Scheduled(cron = "0 10 0 * * ?")
    public void run() {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        try {
            statsService.snapshot(yesterday);
            log.info("统计快照：{} 已汇总", yesterday);
        } catch (Exception e) {
            // 快照失败不能影响服务运行，趋势图缺一天只是少一个点
            log.warn("统计快照失败，日期={}，异常={}", yesterday, e.getClass().getName());
        }
    }
}

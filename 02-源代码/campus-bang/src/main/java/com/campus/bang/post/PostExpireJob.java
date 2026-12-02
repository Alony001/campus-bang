package com.campus.bang.post;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 每日 02:00 把过了截止时间仍「进行中」的帖子置为「已过期」。
 * 这是四态里唯一由系统触发的迁移，作者不能手工把帖子标成过期。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PostExpireJob {

    private final PostService postService;

    @Scheduled(cron = "0 0 2 * * ?")
    public void run() {
        int n = postService.expireOverdue();
        if (n > 0) {
            log.info("过期扫描：{} 条帖子置为已过期", n);
        }
    }
}

package com.campus.bang.guard;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.bang.common.BizException;
import com.campus.bang.guard.mapper.LoginFailMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 登录失败锁定。
 *
 * 两级：同账号 5 次锁 15 分钟，同 IP 20 次锁 1 小时。
 * 为什么两级都要：只锁账号，换个账号继续撞；只锁 IP，换台机器继续撞。
 *
 * 两条边界：
 * 1. 提示语不区分「账号不存在」和「密码错」，也不说「还剩几次」——那等于告诉攻击者进度；
 * 2. 锁定期满自动解锁并清零，不做永久封禁。永久封禁是管理员的权利，不是程序的。
 */
@Component
@RequiredArgsConstructor
public class LoginGuard {

    static final int USER_MAX_FAIL = 5;
    static final int USER_LOCK_MINUTES = 15;
    static final int IP_MAX_FAIL = 20;
    static final int IP_LOCK_MINUTES = 60;

    private final LoginFailMapper mapper;

    /** 登录前调用：还在锁定期就拒绝 */
    public void check(String userName, String ip) {
        ensureNotLocked(userKey(userName), "这个账号", 2005);
        if (ip != null && !ip.isBlank()) {
            ensureNotLocked(ipKey(ip), "这个网络", 2006);
        }
    }

    /** 登录失败时调用：账号与 IP 各加一次 */
    public void onFail(String userName, String ip) {
        bump(userKey(userName), USER_MAX_FAIL, USER_LOCK_MINUTES);
        if (ip != null && !ip.isBlank()) {
            bump(ipKey(ip), IP_MAX_FAIL, IP_LOCK_MINUTES);
        }
    }

    /** 登录成功：清掉账号的失败计数（IP 的不清，防止「撞对一次就重置」） */
    public void onSuccess(String userName) {
        mapper.delete(Wrappers.<LoginFail>lambdaQuery().eq(LoginFail::getFailKey, userKey(userName)));
    }

    public static String userKey(String userName) {
        return "u:" + (userName == null ? "" : userName.trim().toLowerCase());
    }

    public static String ipKey(String ip) {
        return "ip:" + ip;
    }

    private void ensureNotLocked(String key, String what, int code) {
        LoginFail row = mapper.selectOne(Wrappers.<LoginFail>lambdaQuery()
                .eq(LoginFail::getFailKey, key));
        if (row == null || row.getLockedUntil() == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        if (row.getLockedUntil().isAfter(now)) {
            long minutes = Math.max(1, Duration.between(now, row.getLockedUntil()).toMinutes());
            throw BizException.of(code, what + "尝试次数太多了，" + minutes + " 分钟后再试");
        }
    }

    private void bump(String key, int max, int lockMinutes) {
        LocalDateTime now = LocalDateTime.now();
        int updated = mapper.update(null, Wrappers.<LoginFail>lambdaUpdate()
                .eq(LoginFail::getFailKey, key)
                .setSql("fail_count = fail_count + 1")
                .set(LoginFail::getLastFailAt, now));
        if (updated == 0) {
            LoginFail row = new LoginFail();
            row.setFailKey(key);
            row.setFailCount((short) 1);
            row.setLastFailAt(now);
            try {
                mapper.insert(row);
            } catch (DuplicateKeyException e) {
                // 并发下两个请求都走了 insert，后一个转 update
                mapper.update(null, Wrappers.<LoginFail>lambdaUpdate()
                        .eq(LoginFail::getFailKey, key)
                        .setSql("fail_count = fail_count + 1")
                        .set(LoginFail::getLastFailAt, now));
            }
        }

        LoginFail latest = mapper.selectOne(Wrappers.<LoginFail>lambdaQuery()
                .eq(LoginFail::getFailKey, key));
        if (latest != null && latest.getFailCount() != null && latest.getFailCount() >= max) {
            // 锁定并清零：锁定期满后重新给满次数，不是「一次错就再锁」
            mapper.update(null, Wrappers.<LoginFail>lambdaUpdate()
                    .eq(LoginFail::getFailKey, key)
                    .set(LoginFail::getLockedUntil, now.plusMinutes(lockMinutes))
                    .set(LoginFail::getFailCount, (short) 0));
        }
    }

    /** 便于单测：判定某个时刻是否处于锁定期 */
    static boolean isLocked(LocalDateTime lockedUntil, LocalDateTime now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }
}

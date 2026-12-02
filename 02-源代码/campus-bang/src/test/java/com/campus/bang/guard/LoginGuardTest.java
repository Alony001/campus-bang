package com.campus.bang.guard;

import com.campus.bang.TableMeta;
import com.campus.bang.common.BizException;
import com.campus.bang.guard.mapper.LoginFailMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/**
 * 登录失败锁定。两级（账号 5 次／IP 20 次），提示语不透露进度。
 */
class LoginGuardTest {

    private final LoginFailMapper mapper = mock(LoginFailMapper.class);
    private final LoginGuard guard = new LoginGuard(mapper);

    @BeforeAll
    static void initMeta() {
        TableMeta.init(LoginFail.class);
    }

    private static LoginFail row(String key, int count, LocalDateTime lockedUntil) {
        LoginFail r = new LoginFail();
        r.setFailKey(key);
        r.setFailCount((short) count);
        r.setLockedUntil(lockedUntil);
        return r;
    }

    @Test
    void lockedAccountIsRejectedBeforePasswordCheck() {
        when(mapper.selectOne(any())).thenReturn(
                row("u:20220101", 0, LocalDateTime.now().plusMinutes(10)));
        BizException e = assertThrows(BizException.class, () -> guard.check("20220101", null));
        assertEquals(2005, e.getCode());
        assertTrue(e.getMessage().contains("分钟"));
    }

    @Test
    void lockedIpGetsItsOwnCode() {
        when(mapper.selectOne(any())).thenReturn(null)
                .thenReturn(row("ip:1.2.3.4", 0, LocalDateTime.now().plusMinutes(30)));
        BizException e = assertThrows(BizException.class, () -> guard.check("someone", "1.2.3.4"));
        assertEquals(2006, e.getCode());
    }

    @Test
    void expiredLockDoesNotBlock() {
        when(mapper.selectOne(any())).thenReturn(
                row("u:a", 0, LocalDateTime.now().minusMinutes(1)));
        assertDoesNotThrow(() -> guard.check("a", null));
    }

    @Test
    void firstFailureInsertsCounterRow() {
        when(mapper.update(isNull(), any())).thenReturn(0);
        when(mapper.selectOne(any())).thenReturn(row("u:a", 1, null));

        guard.onFail("a", null);

        verify(mapper).insert(any(LoginFail.class));
        // 只有 1 次，没到 5 次，不该写锁定
        verify(mapper, times(1)).update(isNull(), any());
    }

    @Test
    void reachingFiveFailuresLocksTheAccount() {
        when(mapper.update(isNull(), any())).thenReturn(1);
        when(mapper.selectOne(any())).thenReturn(row("u:a", LoginGuard.USER_MAX_FAIL, null));

        guard.onFail("a", null);

        // 一次加计数 + 一次写锁定
        verify(mapper, times(2)).update(isNull(), any());
    }

    @Test
    void ipAndAccountCountedSeparately() {
        when(mapper.update(isNull(), any())).thenReturn(1);
        when(mapper.selectOne(any())).thenReturn(row("u:a", 1, null));

        guard.onFail("a", "9.9.9.9");

        // 账号一次 + IP 一次
        verify(mapper, times(2)).update(isNull(), any());
    }

    @Test
    void successClearsOnlyTheAccountCounter() {
        guard.onSuccess("A");
        verify(mapper).delete(any());
        // key 归一化：大小写与空格不影响
        assertEquals(LoginGuard.userKey("  A "), LoginGuard.userKey("a"));
        assertTrue(LoginGuard.userKey("a").startsWith("u:"));
        assertTrue(LoginGuard.ipKey("1.2.3.4").startsWith("ip:"));
    }

    @Test
    void lockCheckIsPureFunction() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 1, 12, 0);
        assertTrue(LoginGuard.isLocked(now.plusMinutes(1), now));
        assertFalse(LoginGuard.isLocked(now.minusMinutes(1), now));
        assertFalse(LoginGuard.isLocked(null, now));
    }
}

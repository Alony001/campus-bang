package com.campus.bang.auth;

import com.campus.bang.common.BizException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PasswordPolicyTest {

    @Test
    void acceptsReasonablePassword() {
        assertDoesNotThrow(() -> PasswordPolicy.check("campus2026", "20220101"));
        assertDoesNotThrow(() -> PasswordPolicy.check("a1234567", null));
    }

    @Test
    void rejectsShortPassword() {
        BizException e = assertThrows(BizException.class, () -> PasswordPolicy.check("a123456", "u"));
        assertEquals(1001, e.getCode());
        assertTrue(e.getMessage().contains("8"));
    }

    @Test
    void rejectsMissingLetterOrDigit() {
        assertEquals(1001, assertThrows(BizException.class,
                () -> PasswordPolicy.check("12345678", "u")).getCode());
        assertEquals(1001, assertThrows(BizException.class,
                () -> PasswordPolicy.check("abcdefgh", "u")).getCode());
    }

    @Test
    void rejectsWeakListAndAccountEcho() {
        assertEquals(1001, assertThrows(BizException.class,
                () -> PasswordPolicy.check("password1", "u")).getCode());
        assertEquals(1001, assertThrows(BizException.class,
                () -> PasswordPolicy.check("zhangsan2026", "zhangsan")).getCode());
    }

    @Test
    void rejectsOverlongPassword() {
        String longPwd = "a1" + "x".repeat(80);
        assertEquals(1001, assertThrows(BizException.class,
                () -> PasswordPolicy.check(longPwd, "u")).getCode());
    }
}

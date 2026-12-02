package com.campus.bang.auth;

import com.campus.bang.common.BizException;

import java.util.Locale;
import java.util.Set;

/**
 * 注册口令强度。
 *
 * 规则刻意保守，避免把演示用短口令一律判死：
 * 8—64 位、至少一个字母、至少一个数字、不等于账号名、不在弱口令表里。
 * 复杂度（大小写+符号）不做强制，NIST 现行建议也不推荐强制组合规则，
 * 长度与黑名单更有效。
 */
public final class PasswordPolicy {

    private static final Set<String> WEAK = Set.of(
            "12345678", "123456789", "1234567890", "password", "password1", "qwerty123",
            "abc12345", "iloveyou", "admin123", "test1234", "11111111", "88888888");

    private PasswordPolicy() {
    }

    public static void check(String password, String userName) {
        if (password == null || password.length() < 8) {
            throw BizException.of(1001, "密码至少 8 位");
        }
        if (password.length() > 64) {
            throw BizException.of(1001, "密码不能超过 64 位");
        }
        boolean hasLetter = password.chars().anyMatch(Character::isLetter);
        boolean hasDigit = password.chars().anyMatch(Character::isDigit);
        if (!hasLetter || !hasDigit) {
            throw BizException.of(1001, "密码要同时包含字母和数字");
        }
        String lower = password.toLowerCase(Locale.ROOT);
        if (WEAK.contains(lower)) {
            throw BizException.of(1001, "这个密码太常见了，换一个");
        }
        if (userName != null && !userName.isBlank() && lower.contains(userName.toLowerCase(Locale.ROOT))) {
            throw BizException.of(1001, "密码里不要包含账号");
        }
    }
}

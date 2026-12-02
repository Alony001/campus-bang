package com.campus.bang.common;

import cn.dev33.satoken.stp.StpUtil;

/**
 * 当前登录人与角色判断。
 * 角色存在 Sa-Token 会话里（登录时写入），不每次查库；
 * 越权一律抛 1003，不靠前端隐藏入口。
 */
public final class Authz {

    private Authz() {
    }

    public static long uid() {
        return StpUtil.getLoginIdAsLong();
    }

    public static boolean isAdmin() {
        Object role = StpUtil.getSession().get("role");
        return role instanceof Number n && n.intValue() == 1;
    }

    public static void requireAdmin() {
        if (!isAdmin()) {
            throw BizException.of(1003, "只有管理员能做这个");
        }
    }

    /** 作者本人或管理员 */
    public static boolean canManage(Long ownerId) {
        return isAdmin() || (ownerId != null && ownerId == uid());
    }
}

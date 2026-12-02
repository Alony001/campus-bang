package com.campus.bang.notify;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campus.bang.common.Authz;
import com.campus.bang.common.BizException;
import com.campus.bang.common.PageResult;
import com.campus.bang.notify.mapper.NotificationMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 站内通知。
 *
 * 三条约束：
 * 1. 不给自己的行为发通知（自己回复自己）；
 * 2. 通知只是提示，不是数据源 —— 发不出去也不能影响主操作，所以 push 里吞异常只记日志；
 * 3. 已读是单向的，没有「标为未读」——那是给自己找麻烦。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationMapper notificationMapper;

    /**
     * 推一条通知。actorId 是触发动作的人，与接收人相同时直接跳过。
     * 失败不抛异常：通知挂了不该让「发评论」失败。
     */
    public void push(Long userId, Long actorId, String type, String title, String body,
                     String refType, Long refId) {
        if (userId == null || (actorId != null && actorId.equals(userId))) {
            return;
        }
        try {
            Notification n = new Notification();
            n.setUserId(userId);
            n.setType(type);
            n.setTitle(truncate(title, 100));
            n.setBody(truncate(body, 300));
            n.setRefType(refType);
            n.setRefId(refId);
            n.setIsRead((short) 0);
            n.setIsDeleted((short) 0);
            notificationMapper.insert(n);
        } catch (Exception e) {
            log.warn("通知写入失败 userId={} type={} 异常={}", userId, type, e.getClass().getName());
        }
    }

    public PageResult<Notification> page(boolean unreadOnly, long page, long size) {
        Page<Notification> result = notificationMapper.selectPage(new Page<>(page, size),
                Wrappers.<Notification>lambdaQuery()
                        .eq(Notification::getUserId, Authz.uid())
                        .eq(unreadOnly, Notification::getIsRead, (short) 0)
                        .orderByAsc(Notification::getIsRead)
                        .orderByDesc(Notification::getCreateTime));
        return PageResult.of(result.getRecords(), result.getTotal(), page, size);
    }

    public long unreadCount() {
        Long n = notificationMapper.selectCount(Wrappers.<Notification>lambdaQuery()
                .eq(Notification::getUserId, Authz.uid())
                .eq(Notification::getIsRead, (short) 0));
        return n == null ? 0 : n;
    }

    public void markRead(Long id) {
        int affected = notificationMapper.update(null, Wrappers.<Notification>lambdaUpdate()
                .eq(Notification::getId, id)
                .eq(Notification::getUserId, Authz.uid())
                .set(Notification::getIsRead, (short) 1));
        if (affected == 0) {
            throw BizException.of(1004, "这条通知不在了");
        }
    }

    /** 全部已读，返回影响条数 */
    public int markAllRead() {
        return notificationMapper.update(null, Wrappers.<Notification>lambdaUpdate()
                .eq(Notification::getUserId, Authz.uid())
                .eq(Notification::getIsRead, (short) 0)
                .set(Notification::getIsRead, (short) 1));
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    /** 便于单测：通知列表的排序口径 */
    static List<String> orderForTest() {
        return List.of("is_read asc", "create_time desc");
    }
}

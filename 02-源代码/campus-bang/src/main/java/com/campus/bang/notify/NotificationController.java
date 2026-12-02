package com.campus.bang.notify;

import com.campus.bang.common.PageResult;
import com.campus.bang.common.R;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 站内通知。没有「标为未读」，已读是单向的。 */
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @GetMapping
    public R<PageResult<Notification>> page(@RequestParam(defaultValue = "false") boolean unreadOnly,
                                            @RequestParam(defaultValue = "1") long page,
                                            @RequestParam(defaultValue = "20") long size) {
        long safeSize = Math.min(Math.max(size, 1), 50);
        return R.ok(notificationService.page(unreadOnly, Math.max(page, 1), safeSize));
    }

    @GetMapping("/unread-count")
    public R<Long> unreadCount() {
        return R.ok(notificationService.unreadCount());
    }

    @PutMapping("/{id}/read")
    public R<Void> markRead(@PathVariable Long id) {
        notificationService.markRead(id);
        return R.ok();
    }

    @PutMapping("/read-all")
    public R<Integer> markAllRead() {
        return R.ok(notificationService.markAllRead());
    }
}

package com.campus.bang.notify;

import com.campus.bang.notify.mapper.NotificationMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 站内通知：不给自己的行为发通知，通知失败不影响主操作。
 */
class NotificationServiceTest {

    private final NotificationMapper mapper = mock(NotificationMapper.class);
    private final NotificationService service = new NotificationService(mapper);

    @Test
    void pushesToOtherUsers() {
        service.push(9L, 7L, "comment", "有人评论了你的帖子", "请问还有吗", "post", 3L);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(mapper).insert(captor.capture());
        Notification n = captor.getValue();
        assertEquals(9L, n.getUserId());
        assertEquals("comment", n.getType());
        assertEquals("post", n.getRefType());
        assertEquals(3L, n.getRefId());
        assertEquals((short) 0, n.getIsRead());
    }

    @Test
    void neverNotifiesYourself() {
        service.push(7L, 7L, "comment", "自己评论自己", "x", "post", 1L);
        verify(mapper, never()).insert(any(Notification.class));
    }

    @Test
    void ignoresMissingRecipient() {
        service.push(null, 7L, "comment", "没有收件人", "x", "post", 1L);
        verify(mapper, never()).insert(any(Notification.class));
    }

    @Test
    void truncatesOverlongText() {
        service.push(9L, 7L, "reply", "标".repeat(150), "正".repeat(400), "comment", 2L);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(mapper).insert(captor.capture());
        assertEquals(100, captor.getValue().getTitle().length());
        assertEquals(300, captor.getValue().getBody().length());
    }

    @Test
    void insertFailureDoesNotBreakTheMainAction() {
        when(mapper.insert(any(Notification.class))).thenThrow(new RuntimeException("db down"));
        assertDoesNotThrow(() -> service.push(9L, 7L, "join", "有人报名", "x", "post", 1L));
    }

    @Test
    void orderingPutsUnreadFirst() {
        assertEquals("is_read asc", NotificationService.orderForTest().get(0));
    }
}

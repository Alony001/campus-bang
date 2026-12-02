package com.campus.bang.join;

import cn.dev33.satoken.stp.StpUtil;
import com.campus.bang.TableMeta;
import com.campus.bang.common.BizException;
import com.campus.bang.join.mapper.PostJoinMapper;
import com.campus.bang.notify.NotificationService;
import com.campus.bang.post.Post;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.dao.DuplicateKeyException;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

class PostJoinServiceTest {

    private final PostJoinMapper joinMapper = mock(PostJoinMapper.class);
    private final PostMapper postMapper = mock(PostMapper.class);
    private final UserMapper userMapper = mock(UserMapper.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final PostJoinService service =
            new PostJoinService(joinMapper, postMapper, userMapper, notifications);

    private MockedStatic<StpUtil> auth;

    @BeforeAll
    static void initMeta() {
        TableMeta.init(Post.class, PostJoin.class);
    }

    @BeforeEach
    void login() {
        auth = mockStatic(StpUtil.class);
        auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
    }

    @AfterEach
    void close() {
        auth.close();
    }

    private static Post team(long id, long ownerId, Short capacity, Short joined) {
        Post p = new Post();
        p.setId(id);
        p.setUserId(ownerId);
        p.setBoardCode("team");
        p.setStatus((short) 1);
        p.setCapacity(capacity);
        p.setJoinedCount(joined);
        p.setTitle("周三晚羽毛球，缺两人");
        return p;
    }

    @Test
    void cannotJoinYourOwnPost() {
        when(postMapper.selectById(1L)).thenReturn(team(1L, 7L, (short) 4, (short) 1));
        assertEquals(1005, assertThrows(BizException.class, () -> service.join(1L)).getCode());
    }

    @Test
    void postWithoutCapacityIsRejected() {
        when(postMapper.selectById(1L)).thenReturn(team(1L, 9L, null, (short) 0));
        BizException e = assertThrows(BizException.class, () -> service.join(1L));
        assertEquals(1005, e.getCode());
        assertTrue(e.getMessage().contains("私信"));
    }

    @Test
    void closedPostCannotBeJoined() {
        Post closed = team(1L, 9L, (short) 4, (short) 4);
        closed.setStatus((short) 2);
        when(postMapper.selectById(1L)).thenReturn(closed);
        assertEquals(1005, assertThrows(BizException.class, () -> service.join(1L)).getCode());
    }

    @Test
    void fullGroupIsRejectedByTheConditionalUpdate() {
        // update 返回 0 = 没有余位。这就是并发抢最后一个名额时输掉的那一方
        when(postMapper.selectById(1L)).thenReturn(team(1L, 9L, (short) 4, (short) 4));
        when(postMapper.update(isNull(), any())).thenReturn(0);

        BizException e = assertThrows(BizException.class, () -> service.join(1L));
        assertEquals(1005, e.getCode());
        assertTrue(e.getMessage().contains("满"));
        verify(joinMapper, never()).insert(any(PostJoin.class));
    }

    @Test
    void joinSucceedsAndNotifiesTheAuthor() {
        when(postMapper.selectById(1L))
                .thenReturn(team(1L, 9L, (short) 4, (short) 1))
                .thenReturn(team(1L, 9L, (short) 4, (short) 2));
        when(postMapper.update(isNull(), any())).thenReturn(1);
        when(joinMapper.insert(any(PostJoin.class))).thenReturn(1);

        Map<String, Object> out = service.join(1L);
        assertEquals((short) 2, out.get("joinedCount"));
        assertEquals((short) 4, out.get("capacity"));
        assertEquals(false, out.get("closed"));
        verify(notifications).push(eq(9L), eq(7L), eq("join"), any(), any(), eq("post"), eq(1L));
    }

    @Test
    void fillingTheLastSlotClosesTheGroup() {
        when(postMapper.selectById(1L))
                .thenReturn(team(1L, 9L, (short) 2, (short) 1))
                .thenReturn(team(1L, 9L, (short) 2, (short) 2));
        when(postMapper.update(isNull(), any())).thenReturn(1);

        Map<String, Object> out = service.join(1L);
        assertEquals(true, out.get("closed"));
        // 两次 update：占位 + 满员关闭
        verify(postMapper, times(2)).update(isNull(), any());
    }

    @Test
    void duplicateJoinIsRejected() {
        when(postMapper.selectById(1L)).thenReturn(team(1L, 9L, (short) 4, (short) 1));
        when(postMapper.update(isNull(), any())).thenReturn(1);
        when(joinMapper.insert(any(PostJoin.class))).thenThrow(new DuplicateKeyException("uk_join_post_user"));

        assertEquals(1005, assertThrows(BizException.class, () -> service.join(1L)).getCode());
    }

    @Test
    void cannotLeaveAfterTheGroupIsSettled() {
        Post closed = team(1L, 9L, (short) 4, (short) 4);
        closed.setStatus((short) 2);
        when(postMapper.selectById(1L)).thenReturn(closed);

        assertEquals(1005, assertThrows(BizException.class, () -> service.leave(1L)).getCode());
        verify(joinMapper, never()).delete(any());
    }

    @Test
    void leavingWhenNotJoinedSaysSo() {
        when(postMapper.selectById(1L)).thenReturn(team(1L, 9L, (short) 4, (short) 2));
        when(joinMapper.delete(any())).thenReturn(0);

        assertEquals(1005, assertThrows(BizException.class, () -> service.leave(1L)).getCode());
    }

    @Test
    void leavingDecrementsTheCounter() {
        when(postMapper.selectById(1L))
                .thenReturn(team(1L, 9L, (short) 4, (short) 2))
                .thenReturn(team(1L, 9L, (short) 4, (short) 1));
        when(joinMapper.delete(any())).thenReturn(1);

        Map<String, Object> out = service.leave(1L);
        assertEquals((short) 1, out.get("joinedCount"));
        assertEquals(false, out.get("closed"));
    }

    @Test
    void participantListFillsNicknames() {
        PostJoin a = new PostJoin();
        a.setPostId(1L);
        a.setUserId(1L);
        PostJoin b = new PostJoin();
        b.setPostId(1L);
        b.setUserId(3L);
        when(joinMapper.selectList(any())).thenReturn(List.of(a, b));

        User u1 = new User();
        u1.setId(1L);
        u1.setNickName("陈默");
        User u3 = new User();
        u3.setId(3L);
        u3.setNickName("赵一鸣");
        when(userMapper.selectBatchIds(any())).thenReturn(List.of(u1, u3));

        List<PostJoin> list = service.list(1L);
        assertEquals("陈默", list.get(0).getNickName());
        assertEquals("赵一鸣", list.get(1).getNickName());
    }
}

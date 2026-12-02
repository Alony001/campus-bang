package com.campus.bang.relation;

import cn.dev33.satoken.stp.StpUtil;
import com.campus.bang.TableMeta;
import com.campus.bang.common.BizException;
import com.campus.bang.post.Post;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.relation.mapper.ContactMapper;
import com.campus.bang.relation.mapper.FollowMapper;
import com.campus.bang.relation.mapper.UserBlockMapper;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.dao.DuplicateKeyException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

class RelationServiceTest {

    private final FollowMapper followMapper = mock(FollowMapper.class);
    private final ContactMapper contactMapper = mock(ContactMapper.class);
    private final UserBlockMapper blockMapper = mock(UserBlockMapper.class);
    private final UserMapper userMapper = mock(UserMapper.class);
    private final PostMapper postMapper = mock(PostMapper.class);
    private final RelationService service = new RelationService(
            followMapper, contactMapper, blockMapper, userMapper, postMapper);

    private MockedStatic<StpUtil> auth;

    @BeforeAll
    static void initMeta() {
        TableMeta.init(Follow.class, Contact.class, UserBlock.class, User.class, Post.class);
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

    private static User user(long id, String nick) {
        User u = new User();
        u.setId(id);
        u.setNickName(nick);
        return u;
    }

    @Test
    void cannotFollowYourself() {
        assertEquals(1001, assertThrows(BizException.class, () -> service.follow(7L)).getCode());
    }

    @Test
    void cannotFollowSomeoneWhoBlockedYou() {
        when(userMapper.selectById(9L)).thenReturn(user(9L, "对方"));
        when(blockMapper.selectCount(any())).thenReturn(1L);
        assertEquals(1005, assertThrows(BizException.class, () -> service.follow(9L)).getCode());
    }

    @Test
    void followingTwiceIsIdempotent() {
        when(userMapper.selectById(9L)).thenReturn(user(9L, "对方"));
        when(blockMapper.selectCount(any())).thenReturn(0L);
        when(followMapper.insert(any(Follow.class))).thenThrow(new DuplicateKeyException("uk_follow"));
        when(followMapper.selectCount(any())).thenReturn(1L);

        Map<String, Object> out = service.follow(9L);
        assertEquals(true, out.get("following"), "已经关注了不报错，返回当前状态");
    }

    @Test
    void reverseFriendRequestIsAutoAccepted() {
        when(userMapper.selectById(9L)).thenReturn(user(9L, "对方"));
        when(blockMapper.selectCount(any())).thenReturn(0L);
        Contact reverse = new Contact();
        reverse.setId(3L);
        reverse.setUserId(9L);
        reverse.setContactId(7L);
        reverse.setStatus((short) 0);
        when(contactMapper.selectOne(any())).thenReturn(reverse);

        Long id = service.apply(9L, null);
        assertEquals(3L, id, "对方也申请过我，直接互相通过，复用那条记录");
        verify(contactMapper, never()).insert(any(Contact.class));
        verify(contactMapper).update(isNull(), any());
    }

    @Test
    void applyingTwiceIsRejected() {
        when(userMapper.selectById(9L)).thenReturn(user(9L, "对方"));
        when(blockMapper.selectCount(any())).thenReturn(0L);
        when(contactMapper.selectOne(any())).thenReturn(null);
        when(contactMapper.insert(any(Contact.class))).thenThrow(new DuplicateKeyException("uk_contact_pair"));

        assertEquals(1001, assertThrows(BizException.class, () -> service.apply(9L, "球友")).getCode());
    }

    @Test
    void onlyTheReceiverCanAccept() {
        Contact c = new Contact();
        c.setId(5L);
        c.setUserId(9L);
        c.setContactId(8L);
        c.setStatus((short) 0);
        when(contactMapper.selectById(5L)).thenReturn(c);

        assertEquals(1003, assertThrows(BizException.class, () -> service.accept(5L)).getCode());
        verify(contactMapper, never()).update(isNull(), any());
    }

    @Test
    void blockedUserCannotSendMessage() {
        when(blockMapper.selectCount(any())).thenReturn(1L);
        BizException e = assertThrows(BizException.class, () -> service.assertCanMessage(7L, 9L));
        assertEquals(1003, e.getCode());
        assertTrue(e.getMessage().contains("不接收"));
    }

    @Test
    void profileOfSelfSkipsRelationFields() {
        when(userMapper.selectById(7L)).thenReturn(user(7L, "我自己"));
        when(postMapper.selectCount(any())).thenReturn(2L);
        when(followMapper.selectCount(any())).thenReturn(3L);

        var vo = service.profile(7L);
        assertTrue(vo.isSelf());
        assertEquals(2L, vo.getDoneCount());
        assertFalse(vo.isFollowing(), "自己的主页不显示关注按钮状态");
        assertNull(vo.getContactStatus());
    }

    @Test
    void profileOfMissingUserIsNotFound() {
        when(userMapper.selectById(404L)).thenReturn(null);
        assertEquals(1004, assertThrows(BizException.class, () -> service.profile(404L)).getCode());
    }

    @Test
    void contactStatusDistinguishesDirection() {
        when(userMapper.selectById(9L)).thenReturn(user(9L, "对方"));
        when(postMapper.selectCount(any())).thenReturn(0L);
        when(followMapper.selectCount(any())).thenReturn(0L);
        // 对方申请我（待通过）→ 对我而言是「需要我处理」，用 2 表示
        Contact incoming = new Contact();
        incoming.setUserId(9L);
        incoming.setContactId(7L);
        incoming.setStatus((short) 0);
        when(contactMapper.selectOne(any())).thenReturn(null, incoming);

        assertEquals((short) 2, service.profile(9L).getContactStatus());
    }
}

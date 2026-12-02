package com.campus.bang.auth;

import cn.dev33.satoken.stp.StpUtil;
import com.campus.bang.comment.Comment;
import com.campus.bang.comment.mapper.CommentMapper;
import com.campus.bang.common.BizException;
import com.campus.bang.post.Post;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 账号自助的服务层测试：导出、注销。
 *
 * 这里不启动 Spring：AccountController 只依赖三个 mapper + 编码器 + Sa-Token 静态方法，
 * 用 mock 就能把「谁能删、删成什么样、删完能不能再登」这几条规则钉住。
 */
class AccountControllerTest {

    private UserMapper userMapper;
    private PostMapper postMapper;
    private CommentMapper commentMapper;
    private BCryptPasswordEncoder encoder;
    private AccountController controller;
    private MockedStatic<StpUtil> auth;

    private static final long UID = 7L;

    /** LambdaUpdateWrapper 需要实体的列缓存，单测里不连库就得手动初始化 */
    @BeforeAll
    static void initLambdaMetadata() {
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(
                new org.apache.ibatis.builder.MapperBuilderAssistant(
                        new com.baomidou.mybatisplus.core.MybatisConfiguration(), ""),
                User.class);
    }

    @BeforeEach
    void setUp() {
        userMapper = mock(UserMapper.class);
        postMapper = mock(PostMapper.class);
        commentMapper = mock(CommentMapper.class);
        encoder = new BCryptPasswordEncoder();
        controller = new AccountController(userMapper, postMapper, commentMapper, encoder);
        auth = mockStatic(StpUtil.class);
        auth.when(StpUtil::getLoginIdAsLong).thenReturn(UID);
    }

    @AfterEach
    void tearDown() {
        auth.close();
    }

    private User user(short role) {
        User u = new User();
        u.setId(UID);
        u.setUserName("20220101");
        u.setNickName("甲");
        u.setEmail("a@example.com");
        u.setPassword(encoder.encode("campus2026"));
        u.setRole(role);
        u.setStatus((short) 1);
        u.setCreateTime(LocalDateTime.now());
        return u;
    }

    @Test
    void exportContainsOwnDataAndNoPasswordHash() {
        when(userMapper.selectById(UID)).thenReturn(user((short) 0));
        Post p = new Post();
        p.setId(11L);
        p.setBoardCode("trade");
        p.setTitle("出教材");
        p.setStatus((short) 1);
        p.setCreateTime(LocalDateTime.now());
        when(postMapper.selectList(any())).thenReturn(List.of(p));
        Comment c = new Comment();
        c.setId(5L);
        c.setPostId(11L);
        c.setContent("还在吗");
        c.setCreateTime(LocalDateTime.now());
        when(commentMapper.selectList(any())).thenReturn(List.of(c));

        Map<String, Object> data = controller.export().getData();

        assertEquals("20220101", ((Map<?, ?>) data.get("account")).get("userName"));
        assertEquals(1, ((List<?>) data.get("posts")).size());
        assertEquals(1, ((List<?>) data.get("comments")).size());
        assertFalse(String.valueOf(data).contains("$2a$"), "导出不能带密码哈希");
    }

    @Test
    void deleteRejectsWrongPassword() {
        when(userMapper.selectById(UID)).thenReturn(user((short) 0));
        BizException e = assertThrows(BizException.class, () -> controller.delete("wrong-pass-1"));
        assertEquals(2002, e.getCode());
        verify(userMapper, never()).update(any(), any());
        auth.verify(() -> StpUtil.logout(any(Object.class)), never());
    }

    @Test
    void adminCannotDeleteSelf() {
        when(userMapper.selectById(UID)).thenReturn(user((short) 1));
        BizException e = assertThrows(BizException.class, () -> controller.delete("campus2026"));
        assertEquals(1003, e.getCode());
        verify(userMapper, never()).update(any(), any());
    }

    @Test
    void deleteAnonymizesAndKicksSessions() {
        when(userMapper.selectById(UID)).thenReturn(user((short) 0));
        when(userMapper.update(any(), any())).thenReturn(1);

        controller.delete("campus2026");

        verify(userMapper).update(isNull(), any());
        auth.verify(() -> StpUtil.logout(UID));
    }

    @Test
    void logoutAllKicksEverySession() {
        controller.logoutAll();
        auth.verify(() -> StpUtil.logout(UID));
    }

    @Test
    void missingUserIsNotFound() {
        when(userMapper.selectById(UID)).thenReturn(null);
        assertEquals(1004, assertThrows(BizException.class, controller::export).getCode());
        assertEquals(1004, assertThrows(BizException.class, () -> controller.delete("campus2026")).getCode());
    }
}

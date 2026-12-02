package com.campus.bang.comment;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.campus.bang.comment.mapper.CommentMapper;
import com.campus.bang.common.BizException;
import com.campus.bang.post.Post;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.user.mapper.UserMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CommentServiceTest {

    private final CommentMapper comments = mock(CommentMapper.class);
    private final PostMapper posts = mock(PostMapper.class);
    private final CommentService service = new CommentService(comments, posts, mock(UserMapper.class),
            mock(com.campus.bang.guard.RateLimiter.class),
            mock(com.campus.bang.notify.NotificationService.class),
            new com.campus.bang.guard.SensitiveWordFilter("", false));

    @BeforeAll
    static void initializeLambdaMetadataWithoutDatabase() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Post.class);
    }

    @Test
    void zeroRowDeleteDoesNotDecreaseCommentCount() {
        when(comments.selectById(42L)).thenReturn(ownedComment());
        when(comments.deleteById(42L)).thenReturn(0);

        try (var auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            auth.when(StpUtil::getSession).thenReturn(mock(SaSession.class));
            assertDoesNotThrow(() -> service.delete(9L, 42L));
        }

        verify(comments).deleteById(42L);
        verifyNoInteractions(posts);
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void actualDeletionPrecedesExactlyOneCounterDecrementAndDoesNotCascade() {
        when(comments.selectById(42L)).thenReturn(ownedComment());
        when(comments.deleteById(42L)).thenReturn(1);

        try (var auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            auth.when(StpUtil::getSession).thenReturn(mock(SaSession.class));
            service.delete(9L, 42L);
        }

        ArgumentCaptor<LambdaUpdateWrapper<Post>> captor = ArgumentCaptor.forClass((Class) LambdaUpdateWrapper.class);
        InOrder order = inOrder(comments, posts);
        order.verify(comments).selectById(42L);
        order.verify(comments).deleteById(42L);
        order.verify(posts).update(isNull(), captor.capture());
        order.verifyNoMoreInteractions();
        LambdaUpdateWrapper<Post> wrapper = captor.getValue();
        assertTrue(wrapper.getSqlSegment().contains("id ="));
        assertTrue(wrapper.getParamNameValuePairs().containsValue(9L));
        assertEquals("comment_count = GREATEST(comment_count - 1, 0)", wrapper.getSqlSet());
        verify(comments, never()).delete(any());
    }

    @Test
    void missingCommentDoesNotDeleteOrDecreaseCount() {
        when(comments.selectById(42L)).thenReturn(null);
        BizException failure = assertThrows(BizException.class, () -> service.delete(9L, 42L));
        assertEquals(1004, failure.getCode());
        verify(comments, never()).deleteById(42L);
        verifyNoInteractions(posts);
    }

    private static Comment ownedComment() {
        Comment comment = new Comment();
        comment.setId(42L);
        comment.setPostId(9L);
        comment.setUserId(7L);
        return comment;
    }
}

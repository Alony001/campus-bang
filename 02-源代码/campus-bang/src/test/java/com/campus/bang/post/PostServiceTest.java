package com.campus.bang.post;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.campus.bang.common.BizException;
import com.campus.bang.parse.ParseService;
import com.campus.bang.post.dto.PostBo;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.user.mapper.UserMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.time.LocalDateTime;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PostServiceTest {

    private final PostMapper mapper = mock(PostMapper.class);
    private final ParseService parser = mock(ParseService.class);
    private final PostService service = new PostService(mapper, mock(UserMapper.class), parser,
            mock(com.campus.bang.guard.RateLimiter.class),
            mock(com.campus.bang.post.mapper.PostImageMapper.class),
            mock(com.campus.bang.org.OrgService.class),
            new com.campus.bang.guard.SensitiveWordFilter("", false),
            mock(com.campus.bang.media.MediaService.class));
    private MockedStatic<StpUtil> auth;

    @BeforeAll
    static void initializeLambdaMetadataWithoutDatabase() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Post.class);
    }

    @BeforeEach
    void mockOwnerSession() {
        auth = mockStatic(StpUtil.class);
        auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
        auth.when(StpUtil::getSession).thenReturn(mock(SaSession.class));
    }

    @AfterEach
    void closeOwnerSession() {
        auth.close();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 3})
    void expiresInOneConditionalWriteAndReturnsActualRowCount(int affected) {
        when(mapper.update(isNull(), any())).thenReturn(affected);
        LocalDateTime before = LocalDateTime.now();
        assertEquals(affected, service.expireOverdue());
        LocalDateTime after = LocalDateTime.now();

        LambdaUpdateWrapper<Post> wrapper = writtenWrapper();
        String where = wrapper.getSqlSegment();
        String set = wrapper.getSqlSet();
        assertEquals((short) 1, parameter(wrapper, where, "status", "="));
        assertEquals((short) 4, parameter(wrapper, set, "status", "="));
        LocalDateTime now = (LocalDateTime) parameter(wrapper, where, "deadline", "<");
        assertEquals(now, parameter(wrapper, set, "closed_at", "="));
        assertFalse(now.isBefore(before));
        assertFalse(now.isAfter(after));
        verify(mapper, never()).selectList(any());
        verify(mapper, never()).updateById(any(Post.class));
    }

    @Test
    void completionGuardsCurrentStatusAndConcurrentChangeToNews() {
        when(mapper.selectById(9L)).thenReturn(ownedPost((short) 1, "trade"));
        when(mapper.update(isNull(), any())).thenReturn(1);
        service.changeStatus(9L, (short) 2);

        LambdaUpdateWrapper<Post> wrapper = writtenWrapper();
        String where = wrapper.getSqlSegment();
        assertEquals(9L, parameter(wrapper, where, "id", "="));
        assertEquals((short) 1, parameter(wrapper, where, "status", "="));
        assertEquals("news", parameter(wrapper, where, "board_code", "<>"));
        assertEquals((short) 2, parameter(wrapper, wrapper.getSqlSet(), "status", "="));
        verify(mapper, never()).updateById(any(Post.class));
    }

    @Test
    void newsWithdrawalIsStillAllowedButGuardsCurrentStatus() {
        when(mapper.selectById(9L)).thenReturn(ownedPost((short) 1, "news"));
        when(mapper.update(isNull(), any())).thenReturn(1);
        service.changeStatus(9L, (short) 3);

        LambdaUpdateWrapper<Post> wrapper = writtenWrapper();
        String where = wrapper.getSqlSegment();
        assertEquals((short) 1, parameter(wrapper, where, "status", "="));
        assertFalse(where.contains("board_code"));
        assertEquals((short) 3, parameter(wrapper, wrapper.getSqlSet(), "status", "="));
    }

    @ParameterizedTest
    @ValueSource(shorts = {2, 3})
    void reportsConcurrentStatusOrBoardChangeWhenWriteAffectsZeroRows(short target) {
        when(mapper.selectById(9L)).thenReturn(ownedPost((short) 1, "trade"));
        when(mapper.update(isNull(), any())).thenReturn(0);
        BizException failure = assertThrows(BizException.class, () -> service.changeStatus(9L, target));
        assertEquals(1005, failure.getCode());
        LambdaUpdateWrapper<Post> wrapper = writtenWrapper();
        assertEquals((short) 1, parameter(wrapper, wrapper.getSqlSegment(), "status", "="));
        if (target == 2) {
            assertEquals("news", parameter(wrapper, wrapper.getSqlSegment(), "board_code", "<>"));
        }
    }

    @ParameterizedTest
    @ValueSource(shorts = {2, 3, 4})
    void doesNotWriteTransitionsFromTerminalStatuses(short current) {
        when(mapper.selectById(9L)).thenReturn(ownedPost(current, "trade"));
        BizException failure = assertThrows(BizException.class, () -> service.changeStatus(9L, (short) 2));
        assertEquals(1005, failure.getCode());
        verify(mapper, never()).update(any(Post.class), any());
        verify(mapper, never()).update(isNull(), any());
        verify(mapper, never()).updateById(any(Post.class));
    }

    @Test
    void doesNotCompleteAnExistingNewsPost() {
        when(mapper.selectById(9L)).thenReturn(ownedPost((short) 1, "news"));
        BizException failure = assertThrows(BizException.class, () -> service.changeStatus(9L, (short) 2));
        assertEquals(1005, failure.getCode());
        verify(mapper, never()).update(isNull(), any());
    }

    @Test
    void authorCannotDirectlyExpirePost() {
        when(mapper.selectById(9L)).thenReturn(ownedPost((short) 1, "trade"));
        BizException failure = assertThrows(BizException.class, () -> service.changeStatus(9L, (short) 4));
        assertEquals(1005, failure.getCode());
        verify(mapper, never()).update(isNull(), any());
    }

    @Test
    void editingGuardsStatusClearsOptionalFieldsAndReparsesNewText() {
        Post existing = ownedPost((short) 1, "trade");
        existing.setTitle("旧教材 20 元");
        existing.setContent("图书馆");
        existing.setParsedSummary("旧摘要");
        when(mapper.selectById(9L)).thenReturn(existing);
        when(mapper.update(isNull(), any())).thenReturn(1);
        PostBo bo = editedPost();
        service.update(9L, bo);

        LambdaUpdateWrapper<Post> wrapper = writtenWrapper();
        String where = wrapper.getSqlSegment();
        String set = wrapper.getSqlSet();
        assertEquals(9L, parameter(wrapper, where, "id", "="));
        assertEquals((short) 1, parameter(wrapper, where, "status", "="));
        assertEquals(bo.getTitle(), parameter(wrapper, set, "title", "="));
        assertEquals(bo.getContent(), parameter(wrapper, set, "content", "="));
        for (String column : new String[]{"category", "cover_image", "deadline", "capacity"}) {
            assertNull(parameter(wrapper, set, column, "="));
        }
        ArgumentCaptor<Post> parsed = ArgumentCaptor.forClass(Post.class);
        verify(parser).analyzePost(parsed.capture());
        assertEquals(9L, parsed.getValue().getId());
        assertEquals(7L, parsed.getValue().getUserId());
        assertEquals(bo.getTitle(), parsed.getValue().getTitle());
        assertEquals(bo.getContent(), parsed.getValue().getContent());
    }

    @Test
    void zeroRowEditReportsConflictAndDoesNotReparse() {
        when(mapper.selectById(9L)).thenReturn(ownedPost((short) 1, "trade"));
        when(mapper.update(isNull(), any())).thenReturn(0);
        BizException failure = assertThrows(BizException.class, () -> service.update(9L, editedPost()));
        assertEquals(1005, failure.getCode());
        LambdaUpdateWrapper<Post> wrapper = writtenWrapper();
        assertEquals((short) 1, parameter(wrapper, wrapper.getSqlSegment(), "status", "="));
        verifyNoInteractions(parser);
    }

    @Test
    void terminalPostCannotBeEditedOrReparsed() {
        when(mapper.selectById(9L)).thenReturn(ownedPost((short) 2, "trade"));
        BizException failure = assertThrows(BizException.class, () -> service.update(9L, editedPost()));
        assertEquals(1005, failure.getCode());
        verify(mapper, never()).update(isNull(), any());
        verifyNoInteractions(parser);
    }

    private static Post ownedPost(short status, String board) {
        Post post = new Post();
        post.setId(9L);
        post.setUserId(7L);
        post.setStatus(status);
        post.setBoardCode(board);
        return post;
    }

    private static PostBo editedPost() {
        PostBo bo = new PostBo();
        bo.setBoardCode("trade");
        bo.setTitle("普通标题");
        bo.setContent("普通内容");
        return bo;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private LambdaUpdateWrapper<Post> writtenWrapper() {
        ArgumentCaptor<LambdaUpdateWrapper<Post>> captor = ArgumentCaptor.forClass((Class) LambdaUpdateWrapper.class);
        verify(mapper).update(isNull(), captor.capture());
        return captor.getValue();
    }

    private static Object parameter(LambdaUpdateWrapper<Post> wrapper, String sql, String column, String operator) {
        var matcher = Pattern.compile("\\b" + column + "\\s*" + Pattern.quote(operator)
                + "\\s*#\\{ew\\.paramNameValuePairs\\.(\\w+)\\}").matcher(sql);
        assertTrue(matcher.find(), () -> "缺少条件或赋值：" + column + " " + operator + "，SQL=" + sql);
        String key = matcher.group(1);
        assertTrue(wrapper.getParamNameValuePairs().containsKey(key));
        return wrapper.getParamNameValuePairs().get(key);
    }
}

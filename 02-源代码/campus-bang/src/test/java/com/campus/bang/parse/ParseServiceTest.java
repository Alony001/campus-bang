package com.campus.bang.parse;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.campus.bang.parse.mapper.ParseLogMapper;
import com.campus.bang.post.Post;
import com.campus.bang.post.PostService;
import com.campus.bang.post.dto.PostBo;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.user.mapper.UserMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ParseServiceTest {

    private final PostMapper posts = mock(PostMapper.class);
    private final ParseLogMapper logs = mock(ParseLogMapper.class);
    private final ParseService parser = new ParseService(logs, posts, new ObjectMapper(),
            new com.campus.bang.guard.SensitiveWordFilter("代写,刷单", false));

    @BeforeAll
    static void initializeLambdaMetadataWithoutDatabase() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), Post.class);
    }

    @Test
    void editingToUnmatchedTextWritesEmptyTagsAndClearsOldSummary() {
        Post post = new Post();
        post.setId(9L);
        post.setUserId(7L);
        post.setStatus((short) 1);
        post.setTitle("旧教材 20 元");
        post.setContent("图书馆 第三版");
        post.setParsedSummary("教材 · 第三版 · 20 元 · 图书馆");
        when(posts.selectById(9L)).thenReturn(post);
        when(posts.update(isNull(), any())).thenReturn(1);
        // 版本号匹配，解析结果写回成功
        when(posts.updateParsed(anyLong(), anyString(), anyString(), anyInt())).thenReturn(1);

        PostBo bo = new PostBo();
        bo.setBoardCode("trade");
        bo.setTitle("普通标题");
        bo.setContent("普通内容");
        PostService service = new PostService(posts, mock(UserMapper.class), parser,
                mock(com.campus.bang.guard.RateLimiter.class),
                mock(com.campus.bang.post.mapper.PostImageMapper.class),
                mock(com.campus.bang.org.OrgService.class),
                new com.campus.bang.guard.SensitiveWordFilter("", false),
                mock(com.campus.bang.media.MediaService.class));
        try (var auth = mockStatic(StpUtil.class)) {
            auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            auth.when(StpUtil::getSession).thenReturn(mock(SaSession.class));
            service.update(9L, bo);
        }

        verify(posts).updateParsed(eq(9L), eq("{}"), eq(""), anyInt());
        assertEquals("", post.getParsedSummary());
        verify(logs).insertLog(eq(7L), eq("EXTRACT"), eq("post"), eq(9L), anyString(),
                eq(""), eq(0), eq("{}"), anyInt(), eq(2));
    }

    @Test
    void editingToNewMatchingTextReplacesOldParsedFields() throws Exception {
        Post post = new Post();
        post.setId(9L);
        post.setUserId(7L);
        post.setTitle("雨伞 35 元");
        post.setContent("食堂");
        post.setParsedSummary("旧摘要");
        post.setContentVersion(3);
        when(posts.updateParsed(anyLong(), anyString(), anyString(), anyInt())).thenReturn(1);

        parser.analyzePost(post);

        var tags = org.mockito.ArgumentCaptor.forClass(String.class);
        var summary = org.mockito.ArgumentCaptor.forClass(String.class);
        var version = org.mockito.ArgumentCaptor.forClass(Integer.class);
        verify(posts).updateParsed(eq(9L), tags.capture(), summary.capture(), version.capture());
        assertEquals(3, version.getValue(), "必须带上解析时的正文版本号");
        var parsed = new ObjectMapper().readTree(tags.getValue());
        assertEquals(35.0, parsed.get("price").asDouble());
        assertEquals("雨伞", parsed.get("item").asText());
        assertEquals("食堂", parsed.get("place").asText());
        assertEquals("雨伞 · 35 元 · 食堂", summary.getValue());
        assertEquals(summary.getValue(), post.getParsedSummary());
    }

    @Test
    void staleParseResultIsDiscardedWhenVersionMovedOn() {
        // 两个标签页同时编辑：晚到的旧解析影响 0 行，必须丢弃而不是覆盖
        Post post = new Post();
        post.setId(9L);
        post.setUserId(7L);
        post.setTitle("旧标题 20 元");
        post.setContent("北区");
        post.setContentVersion(2);
        post.setParsedSummary("新正文的摘要");
        when(posts.updateParsed(anyLong(), anyString(), anyString(), anyInt())).thenReturn(0);

        parser.analyzePost(post);

        assertEquals("新正文的摘要", post.getParsedSummary(), "旧解析不能覆盖新摘要");
        verify(logs).insertLog(eq(7L), eq("EXTRACT"), eq("post"), eq(9L), anyString(),
                anyString(), anyInt(), anyString(), anyInt(), eq(3));
    }
}

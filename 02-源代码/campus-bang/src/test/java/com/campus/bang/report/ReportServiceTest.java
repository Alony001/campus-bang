package com.campus.bang.report;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.campus.bang.TableMeta;
import com.campus.bang.comment.CommentService;
import com.campus.bang.comment.mapper.CommentMapper;
import com.campus.bang.common.BizException;
import com.campus.bang.post.Post;
import com.campus.bang.post.PostService;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.report.dto.HandleBo;
import com.campus.bang.report.dto.ReportBo;
import com.campus.bang.report.mapper.ReportMapper;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.dao.DuplicateKeyException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ReportServiceTest {

    @BeforeAll
    static void initMeta() {
        TableMeta.init(Report.class, User.class);
    }

    private final ReportMapper reportMapper = mock(ReportMapper.class);
    private final PostMapper postMapper = mock(PostMapper.class);
    private final CommentMapper commentMapper = mock(CommentMapper.class);
    private final UserMapper userMapper = mock(UserMapper.class);
    private final PostService postService = mock(PostService.class);
    private final CommentService commentService = mock(CommentService.class);
    private final ReportService service = new ReportService(
            reportMapper, postMapper, commentMapper, userMapper, postService, commentService,
            mock(com.campus.bang.notify.NotificationService.class));

    private MockedStatic<StpUtil> auth;
    private SaSession session;

    @BeforeEach
    void loginAsAdmin() {
        session = mock(SaSession.class);
        when(session.get("role")).thenReturn(1);
        auth = mockStatic(StpUtil.class);
        auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
        auth.when(StpUtil::getSession).thenReturn(session);
    }

    @AfterEach
    void close() {
        auth.close();
    }

    private static ReportBo bo(String type, long targetId) {
        ReportBo b = new ReportBo();
        b.setTargetType(type);
        b.setTargetId(targetId);
        b.setReasonCode("spam");
        return b;
    }

    @Test
    void severitySeparatesSuspectedIllegalFromMinorViolation() {
        assertEquals((short) 2, ReportService.severity("fraud"));
        assertEquals((short) 2, ReportService.severity("porn"));
        assertEquals((short) 2, ReportService.severity("illegal"));
        assertEquals((short) 1, ReportService.severity("spam"));
        assertEquals((short) 1, ReportService.severity(null));
    }

    @Test
    void reasonLabelsAreStable() {
        assertEquals("广告刷屏", ReportService.reasonLabel("spam"));
        assertEquals("诈骗", ReportService.reasonLabel("fraud"));
        assertEquals("其它", ReportService.reasonLabel("unknown"));
    }

    @Test
    void cannotReportYourself() {
        Post mine = new Post();
        mine.setId(1L);
        mine.setUserId(7L);
        when(postMapper.selectById(1L)).thenReturn(mine);

        assertEquals(1001, assertThrows(BizException.class,
                () -> service.create(bo("post", 1L))).getCode());
        verify(reportMapper, never()).insert(any(Report.class));
    }

    @Test
    void reportingMissingTargetSaysItIsGone() {
        when(postMapper.selectById(404L)).thenReturn(null);
        assertEquals(1004, assertThrows(BizException.class,
                () -> service.create(bo("post", 404L))).getCode());
    }

    @Test
    void duplicateReportIsRejectedByUniqueKey() {
        Post other = new Post();
        other.setId(2L);
        other.setUserId(9L);
        when(postMapper.selectById(2L)).thenReturn(other);
        when(reportMapper.insert(any(Report.class))).thenThrow(new DuplicateKeyException("uk_report_once"));

        assertEquals(1001, assertThrows(BizException.class,
                () -> service.create(bo("post", 2L))).getCode());
    }

    @Test
    void alreadyHandledReportCannotBeHandledAgain() {
        Report r = new Report();
        r.setId(5L);
        r.setStatus((short) 1);
        when(reportMapper.selectById(5L)).thenReturn(r);

        HandleBo h = new HandleBo();
        h.setAction((short) 0);
        assertEquals(1005, assertThrows(BizException.class, () -> service.handle(5L, h)).getCode());
    }

    @Test
    void adminAccountCannotBeBanned() {
        User admin = new User();
        admin.setId(1L);
        admin.setRole((short) 1);
        when(userMapper.selectById(1L)).thenReturn(admin);

        assertEquals(1003, assertThrows(BizException.class,
                () -> service.setUserStatus(1L, (short) 0)).getCode());
    }

    @Test
    void banningWritesStatusInsteadOfDeleting() {
        User normal = new User();
        normal.setId(2L);
        normal.setRole((short) 0);
        when(userMapper.selectById(2L)).thenReturn(normal);

        service.setUserStatus(2L, (short) 0);
        verify(userMapper).update(isNull(), any());
        verify(userMapper, never()).deleteById(anyLong());
    }

    @Test
    void handleWithDeleteActionCallsPostServiceAndClosesSiblingReports() {
        Report r = new Report();
        r.setId(5L);
        r.setStatus((short) 0);
        r.setTargetType("post");
        r.setTargetId(3L);
        when(reportMapper.selectById(5L)).thenReturn(r);

        HandleBo h = new HandleBo();
        h.setAction((short) 1);
        h.setNote("正文是广告");
        service.handle(5L, h);

        verify(postService).delete(3L);
        // 两次 update：一次收口本条，一次收口同对象的其它举报
        verify(reportMapper, times(2)).update(isNull(), any());
    }

    @Test
    void deleteAndBanStillFindsTheOwnerAfterContentIsGone() {
        // action=3 先删内容再封人。删完再按 id 查帖子就查不到了，
        // 所以必须用举报时记下的 targetOwnerId，否则「删并封」永远封不到人。
        Report r = new Report();
        r.setId(5L);
        r.setStatus((short) 0);
        r.setTargetType("post");
        r.setTargetId(3L);
        r.setTargetOwnerId(9L);
        when(reportMapper.selectById(5L)).thenReturn(r);
        when(postMapper.selectById(3L)).thenReturn(null);
        User owner = new User();
        owner.setId(9L);
        owner.setRole((short) 0);
        when(userMapper.selectById(9L)).thenReturn(owner);

        HandleBo h = new HandleBo();
        h.setAction((short) 3);
        service.handle(5L, h);

        verify(postService).delete(3L);
        verify(userMapper).update(isNull(), any());
    }

    @Test
    void rejectActionTouchesNothingButTheReport() {        Report r = new Report();
        r.setId(6L);
        r.setStatus((short) 0);
        r.setTargetType("post");
        r.setTargetId(4L);
        when(reportMapper.selectById(6L)).thenReturn(r);

        HandleBo h = new HandleBo();
        h.setAction((short) 0);
        service.handle(6L, h);

        verify(postService, never()).delete(anyLong());
        verify(commentService, never()).delete(anyLong(), anyLong());
    }

    @Test
    void nonAdminCannotReachAdminQueue() {
        when(session.get("role")).thenReturn(0);
        assertEquals(1003, assertThrows(BizException.class,
                () -> service.adminPage((short) 0, 1, 10)).getCode());
    }
}

package com.campus.bang.report;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.campus.bang.TableMeta;
import com.campus.bang.comment.Comment;
import com.campus.bang.comment.mapper.CommentMapper;
import com.campus.bang.common.BizException;
import com.campus.bang.notify.NotificationService;
import com.campus.bang.post.Post;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.report.mapper.ReportAppealMapper;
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
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/**
 * 举报申诉。三条规则必须有测试守着：
 * 只有被处置人能申诉、一人一案一次、原处置人不能复核自己的案子。
 */
class AppealServiceTest {

    private final ReportAppealMapper appealMapper = mock(ReportAppealMapper.class);
    private final ReportMapper reportMapper = mock(ReportMapper.class);
    private final PostMapper postMapper = mock(PostMapper.class);
    private final CommentMapper commentMapper = mock(CommentMapper.class);
    private final UserMapper userMapper = mock(UserMapper.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final AppealService service = new AppealService(
            appealMapper, reportMapper, postMapper, commentMapper, userMapper, notifications);

    private MockedStatic<StpUtil> auth;
    private SaSession session;

    @BeforeAll
    static void initMeta() {
        TableMeta.init(ReportAppeal.class, Report.class, Post.class, Comment.class, User.class);
    }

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

    private static Report handled(long id, long ownerId, short action, long handledBy) {
        Report r = new Report();
        r.setId(id);
        r.setStatus((short) 1);
        r.setActionTaken(action);
        r.setTargetType("post");
        r.setTargetId(100L);
        r.setTargetOwnerId(ownerId);
        r.setHandledBy(handledBy);
        r.setReasonCode("spam");
        return r;
    }

    @Test
    void onlyThePunishedUserCanAppeal() {
        when(reportMapper.selectById(5L)).thenReturn(handled(5L, 99L, (short) 1, 4L));
        assertEquals(1003, assertThrows(BizException.class,
                () -> service.appeal(5L, "这条不是广告，是我的正常转让帖")).getCode());
    }

    @Test
    void unhandledOrNoActionReportsCannotBeAppealed() {
        Report pending = handled(5L, 7L, (short) 0, 4L);
        pending.setStatus((short) 0);
        when(reportMapper.selectById(5L)).thenReturn(pending);
        assertEquals(1005, assertThrows(BizException.class,
                () -> service.appeal(5L, "还没处理就申诉没意义啊")).getCode());

        Report rejected = handled(6L, 7L, (short) 0, 4L);
        when(reportMapper.selectById(6L)).thenReturn(rejected);
        assertEquals(1005, assertThrows(BizException.class,
                () -> service.appeal(6L, "这条被驳回了不用申诉啊")).getCode());
    }

    @Test
    void appealingTwiceIsRejectedByUniqueKey() {
        when(reportMapper.selectById(5L)).thenReturn(handled(5L, 7L, (short) 1, 4L));
        when(appealMapper.insert(any(ReportAppeal.class))).thenThrow(new DuplicateKeyException("uk_appeal_once"));

        assertEquals(1001, assertThrows(BizException.class,
                () -> service.appeal(5L, "我确实是正常转让，不是广告")).getCode());
    }

    @Test
    void reviewerCannotReviewOwnDecision() {
        ReportAppeal a = new ReportAppeal();
        a.setId(1L);
        a.setReportId(5L);
        a.setStatus((short) 0);
        when(appealMapper.selectById(1L)).thenReturn(a);
        // 处置人就是当前管理员（7）
        when(reportMapper.selectById(5L)).thenReturn(handled(5L, 7L, (short) 1, 7L));

        assertEquals(1003, assertThrows(BizException.class,
                () -> service.review(1L, (short) 1, "维持")).getCode());
        verify(appealMapper, never()).update(isNull(), any());
    }

    @Test
    void revokingRestoresContentAndUnbansUser() {
        ReportAppeal a = new ReportAppeal();
        a.setId(1L);
        a.setReportId(5L);
        a.setAppellantId(7L);
        a.setStatus((short) 0);
        when(appealMapper.selectById(1L)).thenReturn(a);
        // 处置人是另一个管理员（4），当前是 7 —— 可以复核
        when(reportMapper.selectById(5L)).thenReturn(handled(5L, 7L, (short) 3, 4L));
        when(appealMapper.update(isNull(), any())).thenReturn(1);

        service.review(1L, (short) 2, "复核后确认是正常转让");

        verify(postMapper).restoreById(100L);
        verify(userMapper).update(isNull(), any());
        verify(notifications).push(eq(7L), isNull(), eq("report"), contains("撤销"), any(), eq("report"), eq(5L));
    }

    @Test
    void upholdingOnlyWritesTheReview() {
        ReportAppeal a = new ReportAppeal();
        a.setId(1L);
        a.setReportId(5L);
        a.setAppellantId(7L);
        a.setStatus((short) 0);
        when(appealMapper.selectById(1L)).thenReturn(a);
        when(reportMapper.selectById(5L)).thenReturn(handled(5L, 7L, (short) 1, 4L));
        when(appealMapper.update(isNull(), any())).thenReturn(1);

        service.review(1L, (short) 1, "确实是广告");

        verify(postMapper, never()).restoreById(anyLong());
        verify(userMapper, never()).update(isNull(), any());
    }

    @Test
    void alreadyReviewedAppealCannotBeReviewedAgain() {
        ReportAppeal a = new ReportAppeal();
        a.setId(1L);
        a.setStatus((short) 2);
        when(appealMapper.selectById(1L)).thenReturn(a);
        assertEquals(1005, assertThrows(BizException.class,
                () -> service.review(1L, (short) 1, "维持")).getCode());
    }

    @Test
    void decisionMustBeOneOrTwo() {
        ReportAppeal a = new ReportAppeal();
        a.setId(1L);
        a.setStatus((short) 0);
        when(appealMapper.selectById(1L)).thenReturn(a);
        assertEquals(1001, assertThrows(BizException.class,
                () -> service.review(1L, (short) 9, "随便")).getCode());
    }

    @Test
    void nonAdminCannotReachTheQueue() {
        when(session.get("role")).thenReturn(0);
        assertEquals(1003, assertThrows(BizException.class,
                () -> service.adminList((short) 0, 1, 10)).getCode());
    }
}

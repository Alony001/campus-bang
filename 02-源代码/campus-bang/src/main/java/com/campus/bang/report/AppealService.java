package com.campus.bang.report;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campus.bang.comment.mapper.CommentMapper;
import com.campus.bang.common.Authz;
import com.campus.bang.common.BizException;
import com.campus.bang.common.PageResult;
import com.campus.bang.notify.NotificationService;
import com.campus.bang.post.Post;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.report.mapper.ReportAppealMapper;
import com.campus.bang.report.mapper.ReportMapper;
import com.campus.bang.report.vo.PenaltyVo;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 举报申诉。
 *
 * 三条规则，缺一条这个功能就是摆设：
 * 1. **换一名管理员复核**：原处置人不能复核自己的案子。单人既能判又能改判，等于没判。
 * 2. **撤销要真撤销**：不只是把状态改成「已撤销」，还要把内容恢复、把人解封 ——
 *    否则用户看到「已撤销」但帖子还是打不开，那比不撤销更糟。
 * 3. **一人一案一次**：唯一键兜底，避免反复申诉把队列刷爆。
 */
@Service
@RequiredArgsConstructor
public class AppealService {

    private final ReportAppealMapper appealMapper;
    private final ReportMapper reportMapper;
    private final PostMapper postMapper;
    private final CommentMapper commentMapper;
    private final UserMapper userMapper;
    private final NotificationService notificationService;

    /** 提交申诉。只有「已被处置」且「处置生效」的案子才能申诉。 */
    public Long appeal(Long reportId, String reason) {
        Report report = reportMapper.selectById(reportId);
        if (report == null) {
            throw BizException.of(1004, "这条举报不在了");
        }
        if (report.getStatus() == null || report.getStatus() != 1) {
            throw BizException.of(1005, "还没处理，不用申诉");
        }
        if (report.getActionTaken() == null || report.getActionTaken() == 0) {
            throw BizException.of(1005, "这条没有实际处置，不用申诉");
        }
        long uid = Authz.uid();
        if (report.getTargetOwnerId() == null || !report.getTargetOwnerId().equals(uid)) {
            throw BizException.of(1003, "只有被处置的人能申诉");
        }

        ReportAppeal a = new ReportAppeal();
        a.setReportId(reportId);
        a.setAppellantId(uid);
        a.setReason(reason.trim());
        a.setStatus((short) 0);
        a.setIsDeleted((short) 0);
        try {
            appealMapper.insert(a);
        } catch (DuplicateKeyException e) {
            throw BizException.of(1001, "这个案子你已经申诉过了，等复核结果");
        }
        return a.getId();
    }

    /**
     * 我受到的处置 + 申诉状态。工作台用它决定显示「申诉」按钮还是「待复核」。
     * 不返回举报人是谁 —— 那会变成报复指南。
     */
    public List<PenaltyVo> myPenalties() {
        long uid = Authz.uid();
        List<Report> reports = reportMapper.selectList(Wrappers.<Report>lambdaQuery()
                .eq(Report::getTargetOwnerId, uid)
                .eq(Report::getStatus, (short) 1)
                .gt(Report::getActionTaken, (short) 0)
                .orderByDesc(Report::getHandledAt));
        if (reports.isEmpty()) {
            return List.of();
        }
        Map<Long, ReportAppeal> appeals = appealMapper.selectList(Wrappers.<ReportAppeal>lambdaQuery()
                        .eq(ReportAppeal::getAppellantId, uid))
                .stream().collect(Collectors.toMap(ReportAppeal::getReportId, x -> x, (a, b) -> a));

        List<PenaltyVo> out = new ArrayList<>();
        for (Report r : reports) {
            PenaltyVo vo = new PenaltyVo();
            vo.setReportId(r.getId());
            vo.setReasonCode(r.getReasonCode());
            vo.setReasonLabel(ReportService.reasonLabel(r.getReasonCode()));
            vo.setActionTaken(r.getActionTaken());
            vo.setActionLabel(actionLabel(r.getActionTaken()));
            vo.setTargetType(r.getTargetType());
            vo.setTargetTitle(targetTitle(r.getTargetType(), r.getTargetId()));
            vo.setHandledAt(r.getHandledAt());
            vo.setHandleNote(r.getHandleNote());
            ReportAppeal a = appeals.get(r.getId());
            if (a != null) {
                vo.setAppealStatus(a.getStatus());
                vo.setAppealId(a.getId());
            }
            out.add(vo);
        }
        return out;
    }

    /** 复核队列，仅管理员。按「待复核优先、时间倒序」 */
    public PageResult<ReportAppeal> adminList(Short status, long page, long size) {
        Authz.requireAdmin();
        Page<ReportAppeal> result = appealMapper.selectPage(new Page<>(page, size),
                Wrappers.<ReportAppeal>lambdaQuery()
                        .eq(status != null, ReportAppeal::getStatus, status)
                        .orderByAsc(ReportAppeal::getStatus)
                        .orderByDesc(ReportAppeal::getCreateTime));
        enrich(result.getRecords());
        return PageResult.of(result.getRecords(), result.getTotal(), page, size);
    }

    /**
     * 复核。decision：1 维持原处置，2 撤销原处置。
     * 撤销时要真恢复：解封 + 把软删除的内容捞回来。
     */
    @Transactional
    public void review(Long appealId, Short decision, String note) {
        Authz.requireAdmin();
        short d = decision == null ? 0 : decision;
        if (d != 1 && d != 2) {
            throw BizException.of(1001, "结论只能是 1 维持 或 2 撤销");
        }
        ReportAppeal appeal = appealMapper.selectById(appealId);
        if (appeal == null) {
            throw BizException.of(1004, "这条申诉不在了");
        }
        if (appeal.getStatus() == null || appeal.getStatus() != 0) {
            throw BizException.of(1005, "这条申诉已经复核过了");
        }
        Report report = reportMapper.selectById(appeal.getReportId());
        if (report == null) {
            throw BizException.of(1004, "对应的举报不在了");
        }
        long adminId = Authz.uid();
        // 换一名管理员复核：原处置人不能给自己改判
        if (report.getHandledBy() != null && report.getHandledBy() == adminId) {
            throw BizException.of(1003, "换一名管理员复核，原处置人不能改自己的案子");
        }

        if (d == 2) {
            restore(report);
        }

        int affected = appealMapper.update(null, Wrappers.<ReportAppeal>lambdaUpdate()
                .eq(ReportAppeal::getId, appealId)
                .eq(ReportAppeal::getStatus, (short) 0)
                .set(ReportAppeal::getStatus, d)
                .set(ReportAppeal::getReviewerId, adminId)
                .set(ReportAppeal::getReviewedAt, LocalDateTime.now())
                .set(ReportAppeal::getReviewNote, note.trim())
                .set(ReportAppeal::getUpdateBy, adminId));
        if (affected == 0) {
            throw BizException.of(1005, "这条申诉已经被别人复核了");
        }

        notificationService.push(appeal.getAppellantId(), null, "report",
                d == 2 ? "申诉成功，处置已撤销" : "申诉已复核：维持原处置",
                note.trim(), "report", report.getId());
    }

    // ---------------- 内部 ----------------

    /** 撤销原处置：解封 + 恢复内容。两步都要做，只做一半比不做更糟 */
    private void restore(Report report) {
        short action = report.getActionTaken() == null ? 0 : report.getActionTaken();
        if (action == 1 || action == 3) {
            if ("post".equals(report.getTargetType())) {
                postMapper.restoreById(report.getTargetId());
            } else if ("comment".equals(report.getTargetType())) {
                Long postId = commentMapper.selectPostId(report.getTargetId());
                if (commentMapper.restoreById(report.getTargetId()) > 0 && postId != null) {
                    postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                            .eq(Post::getId, postId)
                            .setSql("comment_count = comment_count + 1"));
                }
            }
        }
        if (action == 2 || action == 3) {
            Long ownerId = report.getTargetOwnerId();
            if (ownerId != null) {
                userMapper.update(null, Wrappers.<User>lambdaUpdate()
                        .eq(User::getId, ownerId)
                        .set(User::getStatus, (short) 1)
                        .set(User::getUpdateBy, Authz.uid()));
            }
        }
    }

    private String targetTitle(String type, Long targetId) {
        if ("post".equals(type)) {
            Post p = postMapper.selectById(targetId);
            return p == null ? "（帖子已删除）" : p.getTitle();
        }
        if ("comment".equals(type)) {
            var c = commentMapper.selectById(targetId);
            return c == null ? "（评论已删除）"
                    : (c.getContent() == null ? "" : c.getContent().substring(0, Math.min(c.getContent().length(), 40)));
        }
        User u = userMapper.selectById(targetId);
        return u == null ? "（用户已注销）" : u.getNickName();
    }

    static String actionLabel(Short action) {
        if (action == null) {
            return "无";
        }
        return switch (action) {
            case 1 -> "删除内容";
            case 2 -> "封禁账号";
            case 3 -> "删除并封禁";
            default -> "无";
        };
    }

    private void enrich(List<ReportAppeal> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        List<Long> reportIds = list.stream().map(ReportAppeal::getReportId).distinct().toList();
        Map<Long, Report> reports = reportMapper.selectBatchIds(reportIds).stream()
                .collect(Collectors.toMap(Report::getId, r -> r, (a, b) -> a));
        List<Long> userIds = list.stream().map(ReportAppeal::getAppellantId)
                .filter(Objects::nonNull).distinct().toList();
        Map<Long, String> nicks = new HashMap<>();
        if (!userIds.isEmpty()) {
            userMapper.selectBatchIds(userIds).forEach(u -> nicks.put(u.getId(), u.getNickName()));
        }
        list.forEach(a -> {
            a.setAppellantNick(nicks.getOrDefault(a.getAppellantId(), "同学"));
            Report r = reports.get(a.getReportId());
            if (r != null) {
                a.setReportReason(ReportService.reasonLabel(r.getReasonCode()));
                a.setReportAction(r.getActionTaken());
                a.setReportHandledBy(r.getHandledBy());
                a.setTargetTitle(targetTitle(r.getTargetType(), r.getTargetId()));
            }
        });
    }
}

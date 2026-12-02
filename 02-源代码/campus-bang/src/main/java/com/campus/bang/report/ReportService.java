package com.campus.bang.report;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campus.bang.comment.Comment;
import com.campus.bang.comment.CommentService;
import com.campus.bang.comment.mapper.CommentMapper;
import com.campus.bang.common.Authz;
import com.campus.bang.common.BizException;
import com.campus.bang.common.PageResult;
import com.campus.bang.post.Post;
import com.campus.bang.post.PostService;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.report.dto.HandleBo;
import com.campus.bang.report.dto.ReportBo;
import com.campus.bang.report.mapper.ReportMapper;
import com.campus.bang.report.vo.PublicReportVo;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import cn.dev33.satoken.stp.StpUtil;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 举报与审核。
 *
 * 三个不能省的约束：
 * 1. 同一人对同一对象只能报一次（唯一键 + 捕获 DuplicateKey），否则一个人能刷出 100 条待办；
 * 2. 处置必须留痕：谁处理的、什么时候、做了什么，三项写进同一行；
 * 3. 同一对象的多条举报一起收口 —— 处理完一条，其余的标为已处理，
 *    否则审核队列会永远清不干净。
 */
@Service
@RequiredArgsConstructor
public class ReportService {

    private static final Set<String> REASONS =
            Set.of("spam", "fraud", "abuse", "porn", "illegal", "other");

    private final ReportMapper reportMapper;
    private final PostMapper postMapper;
    private final CommentMapper commentMapper;
    private final UserMapper userMapper;
    private final PostService postService;
    private final CommentService commentService;
    private final com.campus.bang.notify.NotificationService notificationService;

    public Long create(ReportBo bo) {
        if (!REASONS.contains(bo.getReasonCode())) {
            throw BizException.of(1001, "举报理由不在可选范围内");
        }
        long uid = Authz.uid();
        String type = bo.getTargetType();
        Long targetId = bo.getTargetId();

        Long ownerId = resolveOwner(type, targetId);
        if (ownerId == null) {
            throw BizException.of(1004, "举报的对象已经不在了");
        }
        if (ownerId == uid) {
            throw BizException.of(1001, "不用举报自己");
        }

        Report r = new Report();
        r.setTargetType(type);
        r.setTargetId(targetId);
        r.setTargetOwnerId(ownerId);
        r.setReasonCode(bo.getReasonCode());
        r.setDetail(bo.getDetail());
        r.setReporterId(uid);
        r.setStatus((short) 0);
        r.setActionTaken((short) 0);
        r.setIsDeleted((short) 0);
        try {
            reportMapper.insert(r);
        } catch (DuplicateKeyException e) {
            throw BizException.of(1001, "这条你已经举报过了，等管理员处理");
        }
        return r.getId();
    }

    public List<Report> mine() {
        List<Report> list = reportMapper.selectList(Wrappers.<Report>lambdaQuery()
                .eq(Report::getReporterId, Authz.uid())
                .orderByDesc(Report::getCreateTime));
        enrich(list);
        return list;
    }

    /** 审核队列：待处理按「涉嫌违法」在前、时间倒序 */
    public PageResult<Report> adminPage(Short status, long page, long size) {
        Authz.requireAdmin();
        Page<Report> result = reportMapper.selectPage(new Page<>(page, size),
                Wrappers.<Report>lambdaQuery()
                        .eq(status != null, Report::getStatus, status)
                        .orderByAsc(Report::getStatus)
                        .orderByDesc(Report::getCreateTime));
        enrich(result.getRecords());
        result.getRecords().sort((a, b) -> {
            // 待处理优先，同级按严重度倒序，再按时间
            int byStatus = Short.compare(a.getStatus(), b.getStatus());
            if (byStatus != 0) {
                return byStatus;
            }
            int bySeverity = Short.compare(
                    b.getSeverity() == null ? 1 : b.getSeverity(),
                    a.getSeverity() == null ? 1 : a.getSeverity());
            if (bySeverity != 0) {
                return bySeverity;
            }
            return b.getCreateTime().compareTo(a.getCreateTime());
        });
        return PageResult.of(result.getRecords(), result.getTotal(), page, size);
    }

    /**
     * 处置。action：0 无（驳回）1 删除内容 2 封禁用户 3 删除并封禁。
     * 驳回也走这里（action=0），这样「谁看过、为什么驳回」同样留痕。
     */
    @Transactional
    public void handle(Long id, HandleBo bo) {
        Authz.requireAdmin();
        Report r = reportMapper.selectById(id);
        if (r == null) {
            throw BizException.of(1004, "这条举报不在了");
        }
        if (r.getStatus() == null || r.getStatus() != 0) {
            throw BizException.of(1005, "这条举报已经处理过了");
        }
        short action = bo.getAction() == null ? 0 : bo.getAction();
        if (action < 0 || action > 3) {
            throw BizException.of(1001, "处置方式只能是 0—3");
        }

        if (action == 1 || action == 3) {
            deleteTarget(r);
        }
        if (action == 2 || action == 3) {
            banTarget(r);
        }

        LocalDateTime now = LocalDateTime.now();
        long adminId = Authz.uid();
        String note = bo.getNote() == null || bo.getNote().isBlank()
                ? defaultNote(action) : bo.getNote().trim();

        reportMapper.update(null, Wrappers.<Report>lambdaUpdate()
                .eq(Report::getId, id)
                .eq(Report::getStatus, (short) 0)
                .set(Report::getStatus, (short) 1)
                .set(Report::getActionTaken, action)
                .set(Report::getHandledBy, adminId)
                .set(Report::getHandledAt, now)
                .set(Report::getHandleNote, note)
                .set(Report::getUpdateBy, adminId));

        // 同一对象的多条举报一起收口，否则队列永远清不干净
        reportMapper.update(null, Wrappers.<Report>lambdaUpdate()
                .eq(Report::getTargetType, r.getTargetType())
                .eq(Report::getTargetId, r.getTargetId())
                .eq(Report::getStatus, (short) 0)
                .ne(Report::getId, id)
                .set(Report::getStatus, (short) 1)
                .set(Report::getActionTaken, action)
                .set(Report::getHandledBy, adminId)
                .set(Report::getHandledAt, now)
                .set(Report::getHandleNote, "同对象合并处理：" + note));

        // 告诉举报人结果。举报了没下文，下次就没人举报了
        notificationService.push(r.getReporterId(), null, "report",
                "你的举报有结果了", note, "report", id);
    }

    /** 封禁 / 解封。管理员账号不允许被封，避免把自己锁在门外。 */
    public void setUserStatus(Long userId, Short status) {
        Authz.requireAdmin();
        short v = status == null ? 1 : status;
        if (v != 0 && v != 1) {
            throw BizException.of(1001, "状态只能是 0 封禁 或 1 正常");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(1004, "用户不存在");
        }
        if (v == 0 && user.getRole() != null && user.getRole() == 1) {
            throw BizException.of(1003, "不能封管理员账号");
        }
        userMapper.update(null, Wrappers.<User>lambdaUpdate()
                .eq(User::getId, userId)
                .set(User::getStatus, v)
                .set(User::getUpdateBy, Authz.uid()));
    }

    /**
     * 改角色（学生 ↔ 管理员）。
     *
     * 为什么需要它：申诉要求「换一名管理员复核」，只有一名管理员时这条规则就是死结。
     * 不能改自己的角色；角色变化提交后撤销目标的旧会话，下次登录读取新角色。
     */
    public void setUserRole(Long userId, Short role) {
        Authz.requireAdmin();
        short v = role == null ? 0 : role;
        if (v != 0 && v != 1) {
            throw BizException.of(1001, "角色只能是 0 学生 或 1 管理员");
        }
        if (userId != null && userId == Authz.uid()) {
            throw BizException.of(1003, "不能改自己的角色");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(1004, "用户不存在");
        }
        if (Objects.equals(user.getRole(), v)) return;
        int updated = userMapper.update(null, Wrappers.<User>lambdaUpdate()
                .eq(User::getId, userId)
                .set(User::getRole, v)
                .set(User::getUpdateBy, Authz.uid()));
        if (updated > 0) invalidateSessionAfterCommit(userId);
    }

    private void invalidateSessionAfterCommit(Long userId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    StpUtil.kickout(userId);
                }
            });
        } else {
            StpUtil.kickout(userId);
        }
    }

    /** 待处理举报数，管理员看板与首页红点用 */
    public long pendingCount() {
        Long n = reportMapper.selectCount(Wrappers.<Report>lambdaQuery()
                .eq(Report::getStatus, (short) 0));
        return n == null ? 0 : n;
    }

    /**
     * 公示 / 取消公示。只有「已处理且实际处置」的案子能公示 ——
     * 公示一个「驳回」对谁都没意义，反而泄露了被举报人被人举报过。
     */
    public void publish(Long id, boolean published) {
        Authz.requireAdmin();
        Report r = reportMapper.selectById(id);
        if (r == null) {
            throw BizException.of(1004, "这条举报不在了");
        }
        if (published && (r.getStatus() == null || r.getStatus() != 1
                || r.getActionTaken() == null || r.getActionTaken() == 0)) {
            throw BizException.of(1005, "只有实际处置过的案子才能公示");
        }
        reportMapper.update(null, Wrappers.<Report>lambdaUpdate()
                .eq(Report::getId, id)
                .set(Report::getPublished, (short) (published ? 1 : 0))
                .set(Report::getPublishedAt, published ? LocalDateTime.now() : null)
                .set(Report::getUpdateBy, Authz.uid()));
    }

    /** 公示列表，公开可读。不返回举报人与被处置人 */
    public PageResult<PublicReportVo> publicList(long page, long size) {
        Page<Report> result = reportMapper.selectPage(new Page<>(page, size),
                Wrappers.<Report>lambdaQuery()
                        .eq(Report::getPublished, (short) 1)
                        .orderByDesc(Report::getPublishedAt));
        List<PublicReportVo> list = result.getRecords().stream().map(r -> {
            PublicReportVo vo = new PublicReportVo();
            vo.setId(r.getId());
            vo.setReasonLabel(reasonLabel(r.getReasonCode()));
            vo.setActionLabel(AppealService.actionLabel(r.getActionTaken()));
            vo.setTargetType(r.getTargetType());
            vo.setTargetTypeLabel(switch (r.getTargetType() == null ? "" : r.getTargetType()) {
                case "post" -> "帖子";
                case "comment" -> "评论";
                case "user" -> "账号";
                default -> "内容";
            });
            vo.setNote(r.getHandleNote());
            vo.setPublishedAt(r.getPublishedAt());
            return vo;
        }).toList();
        return PageResult.of(list, result.getTotal(), page, size);
    }

    /** 我提交的、还没处理的举报数，工作台「待我回应」用 */
    public long myPendingCount(Long uid) {
        Long n = reportMapper.selectCount(Wrappers.<Report>lambdaQuery()
                .eq(Report::getReporterId, uid)
                .eq(Report::getStatus, (short) 0));
        return n == null ? 0 : n;
    }

    // ---------------- 内部 ----------------

    /** 返回被举报对象的归属人 id；对象不存在返回 null */
    private Long resolveOwner(String type, Long targetId) {
        if ("post".equals(type)) {
            Post p = postMapper.selectById(targetId);
            return p == null ? null : p.getUserId();
        }
        if ("comment".equals(type)) {
            Comment c = commentMapper.selectById(targetId);
            return c == null ? null : c.getUserId();
        }
        if ("user".equals(type)) {
            User u = userMapper.selectById(targetId);
            return u == null ? null : u.getId();
        }
        throw BizException.of(1001, "只能举报帖子、评论或用户");
    }

    private void deleteTarget(Report r) {
        if ("post".equals(r.getTargetType())) {
            postService.delete(r.getTargetId());
        } else if ("comment".equals(r.getTargetType())) {
            Comment c = commentMapper.selectById(r.getTargetId());
            if (c == null) {
                throw BizException.of(1004, "被举报的评论已经不在了");
            }
            commentService.delete(c.getPostId(), c.getId());
        }
        // user 类型没有「删内容」这个动作，只能封禁
    }

    private void banTarget(Report r) {
        // 优先用举报时记下的作者 id：action=3 会先删内容，删完再查帖子就查不到了
        Long ownerId = r.getTargetOwnerId();
        if (ownerId == null) {
            ownerId = switch (r.getTargetType()) {
                case "post" -> {
                    Post p = postMapper.selectById(r.getTargetId());
                    yield p == null ? null : p.getUserId();
                }
                case "comment" -> {
                    Comment c = commentMapper.selectById(r.getTargetId());
                    yield c == null ? null : c.getUserId();
                }
                default -> r.getTargetId();
            };
        }
        if (ownerId == null) {
            throw BizException.of(1004, "被举报的对象已经不在了");
        }
        setUserStatus(ownerId, (short) 0);
    }

    private static String defaultNote(short action) {
        return switch (action) {
            case 1 -> "删除被举报内容";
            case 2 -> "封禁被举报账号";
            case 3 -> "删除内容并封禁账号";
            default -> "未发现违规，驳回";
        };
    }

    /** 补被举报对象摘要与举报人昵称，审核队列要能一眼看懂在审什么 */
    private void enrich(List<Report> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        List<Long> postIds = list.stream().filter(r -> "post".equals(r.getTargetType()))
                .map(Report::getTargetId).distinct().toList();
        List<Long> commentIds = list.stream().filter(r -> "comment".equals(r.getTargetType()))
                .map(Report::getTargetId).distinct().toList();
        List<Long> userIds = list.stream().filter(r -> "user".equals(r.getTargetType()))
                .map(Report::getTargetId).distinct().toList();
        List<Long> reporterIds = list.stream().map(Report::getReporterId)
                .filter(Objects::nonNull).distinct().toList();

        Map<Long, String> postTitles = new HashMap<>();
        if (!postIds.isEmpty()) {
            postMapper.selectBatchIds(postIds).forEach(p -> postTitles.put(p.getId(), p.getTitle()));
        }
        Map<Long, String> commentTexts = new HashMap<>();
        if (!commentIds.isEmpty()) {
            commentMapper.selectBatchIds(commentIds).forEach(c -> commentTexts.put(
                    c.getId(), c.getContent() == null ? "" :
                            c.getContent().substring(0, Math.min(c.getContent().length(), 60))));
        }
        Map<Long, String> userNicks = new HashMap<>();
        if (!userIds.isEmpty()) {
            userMapper.selectBatchIds(userIds).forEach(u -> userNicks.put(u.getId(), u.getNickName()));
        }
        Map<Long, String> reporterNicks = new HashMap<>();
        if (!reporterIds.isEmpty()) {
            userMapper.selectBatchIds(reporterIds).forEach(u -> reporterNicks.put(u.getId(), u.getNickName()));
        }

        list.forEach(r -> {
            r.setSeverity(severity(r.getReasonCode()));
            r.setReporterNick(reporterNicks.getOrDefault(r.getReporterId(), "同学"));
            r.setTargetTitle(switch (r.getTargetType()) {
                case "post" -> postTitles.getOrDefault(r.getTargetId(), "（帖子已删除）");
                case "comment" -> commentTexts.getOrDefault(r.getTargetId(), "（评论已删除）");
                default -> userNicks.getOrDefault(r.getTargetId(), "（用户已注销）");
            });
        });
    }

    /** 分级：涉嫌违法的排前面，一般违规排后面 */
    public static short severity(String reasonCode) {
        if (reasonCode == null) {
            return 1;
        }
        return switch (reasonCode) {
            case "fraud", "porn", "illegal" -> 2;
            default -> 1;
        };
    }

    /** 理由的中文名，前端直接显示，避免两边各写一份映射 */
    public static String reasonLabel(String reasonCode) {
        if (reasonCode == null) {
            return "其它";
        }
        return switch (reasonCode) {
            case "spam" -> "广告刷屏";
            case "fraud" -> "诈骗";
            case "abuse" -> "辱骂攻击";
            case "porn" -> "色情内容";
            case "illegal" -> "涉嫌违法";
            default -> "其它";
        };
    }
}

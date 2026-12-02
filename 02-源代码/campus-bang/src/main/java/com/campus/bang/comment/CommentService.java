package com.campus.bang.comment;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.bang.comment.mapper.CommentMapper;
import com.campus.bang.common.BizException;
import com.campus.bang.post.Post;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CommentService {

    private final CommentMapper commentMapper;
    private final PostMapper postMapper;
    private final UserMapper userMapper;
    private final com.campus.bang.guard.RateLimiter rateLimiter;
    private final com.campus.bang.notify.NotificationService notificationService;
    private final com.campus.bang.guard.SensitiveWordFilter sensitiveWordFilter;

    public List<Comment> listByPost(Long postId) {
        List<Comment> list = commentMapper.selectList(Wrappers.<Comment>lambdaQuery()
                .eq(Comment::getPostId, postId)
                .orderByAsc(Comment::getCreateTime));

        if (!list.isEmpty()) {
            // 批量补昵称，避免 N+1
            List<Long> ids = list.stream().map(Comment::getUserId).distinct().toList();
            Map<Long, String> nickMap = userMapper.selectBatchIds(ids).stream()
                    .collect(Collectors.toMap(User::getId, User::getNickName));
            list.forEach(c -> c.setNickName(nickMap.getOrDefault(c.getUserId(), "同学")));
        }
        return list;
    }

    @Transactional
    public Long create(Long postId, Long parentId, String content) {
        if (!StringUtils.hasText(content)) {
            throw BizException.of(1001, "说点什么吧");
        }
        if (content.length() > 500) {
            throw BizException.of(1001, "评论最多 500 字");
        }
        // 1 分钟 10 条。评论是最容易被刷的地方
        rateLimiter.check("comment:" + StpUtil.getLoginIdAsLong(), 10, 60);
        // 敏感词硬拦：默认关，打开后命中直接 3001
        sensitiveWordFilter.assertClean(null, content);

        Post post = postMapper.selectById(postId);
        if (post == null) {
            throw BizException.of(1004, "这条已经不在了");
        }
        if (post.getStatus() != 1) {
            throw BizException.of(1005, "这件事已经结束，不能再评论");
        }
        Comment parent = null;
        if (parentId != null) {
            parent = commentMapper.selectById(parentId);
            if (parent == null || !parent.getPostId().equals(postId)) {
                throw BizException.of(1004, "回复的那条评论不存在");
            }
        }

        long uid = StpUtil.getLoginIdAsLong();
        Comment c = new Comment();
        c.setPostId(postId);
        c.setUserId(uid);
        c.setParentId(parentId);
        c.setContent(content);
        c.setIsDeleted((short) 0);
        commentMapper.insert(c);

        postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                .eq(Post::getId, postId)
                .setSql("comment_count = comment_count + 1"));

        // 通知：回复了某条评论 → 通知被回复的人；否则通知帖主。自己评论自己不发
        String brief = content.length() > 40 ? content.substring(0, 40) : content;
        if (parent != null) {
            notificationService.push(parent.getUserId(), uid, "reply",
                    "有人回复了你的评论", brief, "comment", parentId);
        }
        notificationService.push(post.getUserId(), uid, parent != null ? "reply" : "comment",
                parent != null ? "有人在你帖子里回复了评论" : "有人评论了你的帖子",
                brief, "post", postId);

        return c.getId();
    }

    /** 改评论：只有作者本人能改 */
    public void update(Long postId, Long id, String content) {
        if (!StringUtils.hasText(content)) {
            throw BizException.of(1001, "说点什么吧");
        }
        if (content.length() > 500) {
            throw BizException.of(1001, "评论最多 500 字");
        }
        Comment c = mustExist(postId, id);
        if (!c.getUserId().equals(StpUtil.getLoginIdAsLong())) {
            throw BizException.of(1003, "只能改自己的评论");
        }
        Comment update = new Comment();
        update.setId(id);
        update.setContent(content);
        commentMapper.updateById(update);
    }

    /** 删评论：作者本人或管理员，软删除并回退计数 */
    @Transactional
    public void delete(Long postId, Long id) {
        Comment c = mustExist(postId, id);

        long uid = StpUtil.getLoginIdAsLong();
        Object role = StpUtil.getSession().get("role");
        boolean admin = role instanceof Number n && n.intValue() == 1;
        if (!c.getUserId().equals(uid) && !admin) {
            throw BizException.of(1003, "只能删自己的评论");
        }

        if (commentMapper.deleteById(id) == 0) {
            return;
        }

        postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                .eq(Post::getId, postId)
                .setSql("comment_count = GREATEST(comment_count - 1, 0)"));
    }

    private Comment mustExist(Long postId, Long id) {
        Comment c = commentMapper.selectById(id);
        if (c == null || !c.getPostId().equals(postId)) {
            throw BizException.of(1004, "评论不存在");
        }
        return c;
    }
}

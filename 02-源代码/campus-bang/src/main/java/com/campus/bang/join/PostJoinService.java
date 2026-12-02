package com.campus.bang.join;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campus.bang.common.Authz;
import com.campus.bang.common.BizException;
import com.campus.bang.common.PageResult;
import com.campus.bang.join.mapper.PostJoinMapper;
import com.campus.bang.notify.NotificationService;
import com.campus.bang.post.Post;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 组队报名。
 *
 * 并发要点：抢最后一个名额不能「先查再写」。
 * 用一条带条件的 UPDATE（`joined_count &lt; capacity`）让数据库裁决，
 * 影响行数为 0 就是满了 —— 三个人同时抢一个位子只会有一个成功。
 *
 * 满员即终态：`status` 置 2，与作者手动办结走同一条规则「终态不可回退」。
 * 所以满员之后不能取消报名 —— 要么在满员前退，要么就定了。
 */
@Service
@RequiredArgsConstructor
public class PostJoinService {

    private final PostJoinMapper joinMapper;
    private final PostMapper postMapper;
    private final UserMapper userMapper;
    private final NotificationService notificationService;

    @Transactional
    public Map<String, Object> join(Long postId) {
        Post post = mustOpen(postId);
        long uid = Authz.uid();

        if (post.getUserId() == uid) {
            throw BizException.of(1005, "不能报自己的名");
        }
        if (post.getCapacity() == null || post.getCapacity() <= 0) {
            throw BizException.of(1005, "这个帖子没有人数上限，直接私信他就行");
        }
        if ("news".equals(post.getBoardCode())) {
            throw BizException.of(1005, "通知类不能报名");
        }

        // 一条 SQL 完成「检查有余位 + 占位」，并发安全
        int occupied = postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                .eq(Post::getId, postId)
                .eq(Post::getStatus, (short) 1)
                .apply("joined_count < capacity")
                .setSql("joined_count = joined_count + 1"));
        if (occupied == 0) {
            throw BizException.of(1005, "名额已经满了");
        }

        PostJoin row = new PostJoin();
        row.setPostId(postId);
        row.setUserId(uid);
        row.setIsDeleted((short) 0);
        try {
            joinMapper.insert(row);
        } catch (DuplicateKeyException e) {
            // 已报过名：把刚才占的位子还回去（事务回滚会处理，这里显式说明意图）
            throw BizException.of(1005, "你已经报过名了");
        }

        Post latest = postMapper.selectById(postId);
        short joined = latest == null || latest.getJoinedCount() == null ? 1 : latest.getJoinedCount();
        short capacity = latest == null || latest.getCapacity() == null ? 1 : latest.getCapacity();
        boolean closed = false;
        if (joined >= capacity) {
            // 满员自动关闭：条件更新，避免把已被作者撤回的帖子改回终态
            int c = postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                    .eq(Post::getId, postId)
                    .eq(Post::getStatus, (short) 1)
                    .apply("joined_count >= capacity")
                    .set(Post::getStatus, (short) 2)
                    .set(Post::getClosedAt, LocalDateTime.now()));
            closed = c > 0;
            if (closed) {
                notificationService.push(latest.getUserId(), uid, "join",
                        "你的组队满员了", latest.getTitle() + "（" + joined + "/" + capacity + "）已自动关闭",
                        "post", postId);
            }
        } else {
            notificationService.push(latest.getUserId(), uid, "join",
                    "有人报名了你的组队", latest.getTitle() + "（" + joined + "/" + capacity + "）",
                    "post", postId);
        }

        Map<String, Object> out = new HashMap<>();
        out.put("joinedCount", joined);
        out.put("capacity", capacity);
        out.put("closed", closed);
        return out;
    }

    /** 取消报名。满员关闭后不允许退 —— 终态不可回退，与作者办结同一条规则。 */
    @Transactional
    public Map<String, Object> leave(Long postId) {
        Post post = postMapper.selectById(postId);
        if (post == null) {
            throw BizException.of(1004, "这条已经不在了");
        }
        if (post.getStatus() != null && post.getStatus() == 2) {
            throw BizException.of(1005, "这件事已经定了，不能再退");
        }
        long uid = Authz.uid();
        int removed = joinMapper.delete(Wrappers.<PostJoin>lambdaQuery()
                .eq(PostJoin::getPostId, postId)
                .eq(PostJoin::getUserId, uid));
        if (removed == 0) {
            throw BizException.of(1005, "你还没报名");
        }
        postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                .eq(Post::getId, postId)
                .setSql("joined_count = GREATEST(joined_count - 1, 0)"));

        Post latest = postMapper.selectById(postId);
        Map<String, Object> out = new HashMap<>();
        out.put("joinedCount", latest == null ? 0 : latest.getJoinedCount());
        out.put("capacity", latest == null ? 0 : latest.getCapacity());
        out.put("closed", false);
        return out;
    }

    /** 报名名单。作者能看到谁报了，其他人也能看 —— 校园场景里这是公开信息。 */
    public List<PostJoin> list(Long postId) {
        List<PostJoin> list = joinMapper.selectList(Wrappers.<PostJoin>lambdaQuery()
                .eq(PostJoin::getPostId, postId)
                .orderByAsc(PostJoin::getCreateTime));
        if (list.isEmpty()) {
            return list;
        }
        List<Long> ids = list.stream().map(PostJoin::getUserId).distinct().toList();
        Map<Long, String> nicks = userMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(User::getId, User::getNickName));
        list.forEach(j -> j.setNickName(nicks.getOrDefault(j.getUserId(), "同学")));
        return list;
    }

    /** 我报名的帖子 */
    public PageResult<Post> myJoined(long page, long size) {
        Page<PostJoin> result = joinMapper.selectPage(new Page<>(page, size),
                Wrappers.<PostJoin>lambdaQuery()
                        .eq(PostJoin::getUserId, Authz.uid())
                        .orderByDesc(PostJoin::getCreateTime));
        List<Long> postIds = result.getRecords().stream().map(PostJoin::getPostId).toList();
        if (postIds.isEmpty()) {
            return PageResult.of(List.of(), result.getTotal(), page, size);
        }
        Map<Long, Post> byId = postMapper.selectBatchIds(postIds).stream()
                .collect(Collectors.toMap(Post::getId, p -> p));
        List<Post> ordered = postIds.stream().map(byId::get).filter(p -> p != null).toList();
        List<Long> uids = ordered.stream().map(Post::getUserId).distinct().toList();
        if (!uids.isEmpty()) {
            Map<Long, String> nicks = userMapper.selectBatchIds(uids).stream()
                    .collect(Collectors.toMap(User::getId, User::getNickName));
            ordered.forEach(p -> p.setNickName(nicks.getOrDefault(p.getUserId(), "同学")));
        }
        return PageResult.of(ordered, result.getTotal(), page, size);
    }

    private Post mustOpen(Long postId) {
        Post post = postMapper.selectById(postId);
        if (post == null) {
            throw BizException.of(1004, "这条已经不在了");
        }
        if (post.getStatus() == null || post.getStatus() != 1) {
            throw BizException.of(1005, "这件事已经结束，不能再报名");
        }
        return post;
    }
}

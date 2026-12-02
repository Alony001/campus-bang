package com.campus.bang.im;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.bang.common.BizException;
import com.campus.bang.im.mapper.ConversationMapper;
import com.campus.bang.im.mapper.MessageMapper;
import com.campus.bang.im.vo.ConversationVo;
import com.campus.bang.im.vo.MessageVo;
import com.campus.bang.post.Post;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 私信。两条铁律：
 * 1. 会话唯一性由数据库唯一键 (post_key, user_a_id, user_b_id) 保证，不靠代码判断；
 * 2. 只有会话的两个参与方能读，**管理员也没有豁免**。
 */
@Service
@RequiredArgsConstructor
public class ImService {

    private final ConversationMapper convMapper;
    private final MessageMapper msgMapper;
    private final UserMapper userMapper;
    private final PostMapper postMapper;
    private final com.campus.bang.relation.RelationService relationService;

    /** 发起或复用会话。postId 可空（无帖私信）。 */
    public Long open(Long postId, Long targetUserId) {
        long me = StpUtil.getLoginIdAsLong();
        if (targetUserId == null) {
            throw BizException.of(1001, "要跟谁聊？");
        }
        if (targetUserId == me) {
            throw BizException.of(1001, "不能跟自己聊");
        }
        if (userMapper.selectById(targetUserId) == null) {
            throw BizException.of(1004, "这个用户不存在");
        }
        if (postId != null && postMapper.selectById(postId) == null) {
            throw BizException.of(1004, "这条已经不在了");
        }

        long a = Math.min(me, targetUserId);
        long b = Math.max(me, targetUserId);
        long key = postId == null ? 0L : postId;

        Conversation exist = find(key, a, b);
        if (exist != null) {
            return exist.getId();
        }

        Conversation c = new Conversation();
        c.setPostId(postId);
        c.setUserAId(a);
        c.setUserBId(b);
        c.setLastMessageAt(LocalDateTime.now());
        try {
            convMapper.insert(c);
        } catch (DuplicateKeyException e) {
            // 并发下两个人同时点「联系他」，唯一键会挡住一个，这里复用已存在的那条
            Conversation again = find(key, a, b);
            if (again == null) {
                throw e;
            }
            return again.getId();
        }
        return c.getId();
    }

    private Conversation find(long postKey, long a, long b) {
        return convMapper.selectOne(Wrappers.<Conversation>lambdaQuery()
                .eq(Conversation::getPostKey, postKey)
                .eq(Conversation::getUserAId, a)
                .eq(Conversation::getUserBId, b));
    }

    /** 我的会话列表 */
    public List<ConversationVo> list() {
        long me = StpUtil.getLoginIdAsLong();
        List<Conversation> convs = convMapper.selectList(Wrappers.<Conversation>lambdaQuery()
                .and(w -> w.eq(Conversation::getUserAId, me).or().eq(Conversation::getUserBId, me))
                .orderByDesc(Conversation::getLastMessageAt));
        if (convs.isEmpty()) {
            return List.of();
        }

        List<Long> convIds = convs.stream().map(Conversation::getId).toList();
        List<Long> peerIds = convs.stream()
                .map(c -> c.getUserAId().equals(me) ? c.getUserBId() : c.getUserAId())
                .distinct().toList();
        Map<Long, String> nickMap = userMapper.selectBatchIds(peerIds).stream()
                .collect(Collectors.toMap(User::getId, User::getNickName));

        List<Long> postIds = convs.stream().map(Conversation::getPostId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        Map<Long, String> postMap = postIds.isEmpty() ? Map.of()
                : postMapper.selectBatchIds(postIds).stream()
                    .collect(Collectors.toMap(Post::getId, Post::getTitle));

        // 每个会话取最后一条
        List<Message> all = msgMapper.selectList(Wrappers.<Message>lambdaQuery()
                .in(Message::getConversationId, convIds)
                .orderByDesc(Message::getCreateTime));
        Map<Long, Message> lastMap = new HashMap<>();
        for (Message m : all) {
            lastMap.putIfAbsent(m.getConversationId(), m);
        }

        Map<Long, Integer> unreadMap = new HashMap<>();
        List<Map<String, Object>> rows = msgMapper.selectMaps(new QueryWrapper<Message>()
                .select("conversation_id AS cid, COUNT(*) AS cnt")
                .in("conversation_id", convIds)
                .ne("sender_id", me)
                .eq("is_read", 0)
                .groupBy("conversation_id"));
        for (Map<String, Object> r : rows) {
            Object cid = r.get("cid");
            Object cnt = r.get("cnt");
            if (cid instanceof Number n1 && cnt instanceof Number n2) {
                unreadMap.put(n1.longValue(), n2.intValue());
            }
        }

        List<ConversationVo> out = new ArrayList<>();
        for (Conversation c : convs) {
            ConversationVo vo = new ConversationVo();
            vo.setId(c.getId());
            vo.setPostId(c.getPostId());
            vo.setPostTitle(c.getPostId() == null ? null : postMap.get(c.getPostId()));

            Long peer = c.getUserAId().equals(me) ? c.getUserBId() : c.getUserAId();
            vo.setPeerId(peer);
            vo.setPeerNick(nickMap.getOrDefault(peer, "同学"));

            Message last = lastMap.get(c.getId());
            if (last != null) {
                vo.setLastContent(display(last));
                vo.setLastTime(last.getCreateTime());
            }
            vo.setUnread(unreadMap.getOrDefault(c.getId(), 0));
            out.add(vo);
        }
        return out;
    }

    /** 会话里的消息。非参与方一律 4001，管理员也不例外。 */
    public List<MessageVo> messages(Long convId) {
        long me = StpUtil.getLoginIdAsLong();
        mustParticipant(convId, me);

        List<Message> list = msgMapper.selectList(Wrappers.<Message>lambdaQuery()
                .eq(Message::getConversationId, convId)
                .orderByAsc(Message::getCreateTime));
        if (list.isEmpty()) {
            return List.of();
        }

        List<Long> senderIds = list.stream().map(Message::getSenderId).distinct().toList();
        Map<Long, String> nickMap = userMapper.selectBatchIds(senderIds).stream()
                .collect(Collectors.toMap(User::getId, User::getNickName));

        LocalDateTime now = LocalDateTime.now();
        List<MessageVo> out = new ArrayList<>();
        for (Message m : list) {
            MessageVo vo = new MessageVo();
            vo.setId(m.getId());
            vo.setSenderId(m.getSenderId());
            vo.setSenderNick(nickMap.getOrDefault(m.getSenderId(), "同学"));
            vo.setType(m.getType());
            vo.setCreateTime(m.getCreateTime());
            vo.setMine(m.getSenderId().equals(me));

            boolean expired = m.getType() != null && m.getType() == 2
                    && m.getExpireAt() != null && m.getExpireAt().isBefore(now);
            vo.setExpired(expired);
            vo.setContent(expired ? "（联系方式已过期）" : m.getContent());
            out.add(vo);
        }
        return out;
    }

    @Transactional
    public Long send(Long convId, String content, Short type, Integer ttlHours) {
        long me = StpUtil.getLoginIdAsLong();
        mustParticipant(convId, me);

        // 黑名单：对方拉黑了我，我就发不出去。这条检查放在内容校验之前，
        // 免得被拉黑的人靠「内容是否合法」的报错反推自己被拉黑了
        Conversation conv = convMapper.selectById(convId);
        if (conv != null) {
            long peer = conv.getUserAId() == me ? conv.getUserBId() : conv.getUserAId();
            relationService.assertCanMessage(me, peer);
        }

        if (!StringUtils.hasText(content)) {
            throw BizException.of(1001, "说点什么吧");
        }
        if (content.length() > 1000) {
            throw BizException.of(1001, "一条最多 1000 字");
        }

        short t = type == null ? 1 : type;
        if (t != 1 && t != 2) {
            throw BizException.of(1001, "消息类型不对");
        }

        Message m = new Message();
        m.setConversationId(convId);
        m.setSenderId(me);
        m.setContent(content.trim());
        m.setType(t);
        // is_read 表示「对方读没读」。自己发的消息一律未读，未读数统计会排除发送者本人
        m.setIsRead((short) 0);
        if (t == 2) {
            int hours = (ttlHours == null || ttlHours <= 0) ? 24 : Math.min(ttlHours, 168);
            m.setExpireAt(LocalDateTime.now().plusHours(hours));
        }
        msgMapper.insert(m);

        Conversation up = new Conversation();
        up.setId(convId);
        up.setLastMessageAt(LocalDateTime.now());
        convMapper.updateById(up);

        return m.getId();
    }

    /** 把对方发来的消息标记为已读 */
    public void markRead(Long convId) {
        long me = StpUtil.getLoginIdAsLong();
        mustParticipant(convId, me);
        msgMapper.update(null, Wrappers.<Message>lambdaUpdate()
                .eq(Message::getConversationId, convId)
                .ne(Message::getSenderId, me)
                .eq(Message::getIsRead, (short) 0)
                .set(Message::getIsRead, (short) 1));
    }

    private Conversation mustParticipant(Long convId, long me) {
        Conversation c = convMapper.selectById(convId);
        if (c == null) {
            throw BizException.of(1004, "会话不存在");
        }
        // 这里刻意不判断角色：管理员也不是参与方，一样读不到
        if (!c.getUserAId().equals(me) && !c.getUserBId().equals(me)) {
            throw BizException.of(4001, "无权访问这个会话");
        }
        return c;
    }

    /** 列表里展示的摘要，过期的联系方式不泄露正文 */
    private String display(Message m) {
        boolean expired = m.getType() != null && m.getType() == 2
                && m.getExpireAt() != null && m.getExpireAt().isBefore(LocalDateTime.now());
        if (expired) {
            return "（联系方式已过期）";
        }
        return m.getContent();
    }
}

package com.campus.bang.relation;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.bang.common.Authz;
import com.campus.bang.common.BizException;
import com.campus.bang.post.Post;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.relation.mapper.ContactMapper;
import com.campus.bang.relation.mapper.FollowMapper;
import com.campus.bang.relation.mapper.UserBlockMapper;
import com.campus.bang.relation.vo.ContactVo;
import com.campus.bang.relation.vo.UserProfileVo;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 关系：关注、通讯录、黑名单。
 *
 * 三条设计取舍：
 * 1. **关注单向、不需要同意**，通讯录才需要。两者的区别是「我想看他」和「我们认识」。
 * 2. **黑名单只挡私信与关注**，不屏蔽帖子。混在一起用户就不知道自己到底屏蔽了什么。
 * 3. **反向申请自动通过**：A 申请 B、B 也申请 A 时，第二次申请直接把第一条置为已通过 ——
 *    两个人都想要，没必要再来回点一次。
 */
@Service
@RequiredArgsConstructor
public class RelationService {

    private final FollowMapper followMapper;
    private final ContactMapper contactMapper;
    private final UserBlockMapper blockMapper;
    private final UserMapper userMapper;
    private final PostMapper postMapper;

    // ---------------- 关注 ----------------

    @Transactional
    public Map<String, Object> follow(Long targetId) {
        long uid = Authz.uid();
        requireOther(targetId);
        if (isBlockedBy(targetId, uid)) {
            throw BizException.of(1005, "对方设置了不接收关注");
        }
        Follow f = new Follow();
        f.setFollowerId(uid);
        f.setFolloweeId(targetId);
        f.setIsDeleted((short) 0);
        try {
            followMapper.insert(f);
        } catch (DuplicateKeyException ignore) {
            // 已经关注了：幂等，不报错
        }
        return followState(targetId);
    }

    public Map<String, Object> unfollow(Long targetId) {
        requireOther(targetId);
        followMapper.delete(Wrappers.<Follow>lambdaQuery()
                .eq(Follow::getFollowerId, Authz.uid())
                .eq(Follow::getFolloweeId, targetId));
        return followState(targetId);
    }

    public Map<String, Object> followState(Long targetId) {
        long uid = Authz.uid();
        Long n = followMapper.selectCount(Wrappers.<Follow>lambdaQuery()
                .eq(Follow::getFollowerId, uid)
                .eq(Follow::getFolloweeId, targetId));
        Map<String, Object> out = new HashMap<>();
        out.put("following", n != null && n > 0);
        out.put("followerCount", countFollowers(targetId));
        return out;
    }

    /** 我关注的人，给「关注流」用 */
    public List<Long> followingIds() {
        return followMapper.selectList(Wrappers.<Follow>lambdaQuery()
                        .eq(Follow::getFollowerId, Authz.uid()))
                .stream().map(Follow::getFolloweeId).toList();
    }

    /** 关注列表（带昵称），给关系页用 */
    public List<ContactVo> followingList() {
        List<Follow> rows = followMapper.selectList(Wrappers.<Follow>lambdaQuery()
                .eq(Follow::getFollowerId, Authz.uid())
                .orderByDesc(Follow::getCreateTime));
        return followToVo(rows, true);
    }

    /** 粉丝列表 */
    public List<ContactVo> followerList() {
        List<Follow> rows = followMapper.selectList(Wrappers.<Follow>lambdaQuery()
                .eq(Follow::getFolloweeId, Authz.uid())
                .orderByDesc(Follow::getCreateTime));
        return followToVo(rows, false);
    }

    // ---------------- 通讯录 ----------------

    public List<ContactVo> contacts() {
        long uid = Authz.uid();
        List<Contact> rows = contactMapper.selectList(Wrappers.<Contact>lambdaQuery()
                .and(w -> w.eq(Contact::getUserId, uid).or().eq(Contact::getContactId, uid))
                .eq(Contact::getStatus, (short) 1)
                .orderByDesc(Contact::getUpdateTime));
        return toVo(rows, uid);
    }

    /** 别人申请我的，待通过 */
    public List<ContactVo> requests() {
        long uid = Authz.uid();
        List<Contact> rows = contactMapper.selectList(Wrappers.<Contact>lambdaQuery()
                .eq(Contact::getContactId, uid)
                .eq(Contact::getStatus, (short) 0)
                .orderByDesc(Contact::getCreateTime));
        return toVo(rows, uid);
    }

    @Transactional
    public Long apply(Long targetId, String remark) {
        long uid = Authz.uid();
        requireOther(targetId);
        if (isBlockedBy(targetId, uid)) {
            throw BizException.of(1005, "对方设置了不接收好友申请");
        }

        // 对方已经申请过我 → 直接互相通过，不用再来回点
        Contact reverse = contactMapper.selectOne(Wrappers.<Contact>lambdaQuery()
                .eq(Contact::getUserId, targetId)
                .eq(Contact::getContactId, uid));
        if (reverse != null && reverse.getStatus() != null) {
            if (reverse.getStatus() == 0) {
                contactMapper.update(null, Wrappers.<Contact>lambdaUpdate()
                        .eq(Contact::getId, reverse.getId())
                        .set(Contact::getStatus, (short) 1)
                        .set(Contact::getUpdateBy, uid));
                return reverse.getId();
            }
            if (reverse.getStatus() == 1) {
                // 已经是好友：再申请一次会插入第二条记录，通讯录里就会出现两个同名条目
                throw BizException.of(1001, "你们已经是好友了");
            }
        }

        Contact c = new Contact();
        c.setUserId(uid);
        c.setContactId(targetId);
        c.setRemark(remark == null || remark.isBlank() ? null : remark.trim());
        c.setStatus((short) 0);
        c.setIsDeleted((short) 0);
        try {
            contactMapper.insert(c);
        } catch (DuplicateKeyException e) {
            throw BizException.of(1001, "已经申请过了，等对方通过");
        }
        return c.getId();
    }

    public void accept(Long id) {
        Contact c = mustBeReceiver(id);
        if (c.getStatus() == null || c.getStatus() != 0) {
            throw BizException.of(1005, "这条申请已经处理过了");
        }
        contactMapper.update(null, Wrappers.<Contact>lambdaUpdate()
                .eq(Contact::getId, id)
                .eq(Contact::getStatus, (short) 0)
                .set(Contact::getStatus, (short) 1)
                .set(Contact::getUpdateBy, Authz.uid()));
    }

    public void reject(Long id) {
        Contact c = mustBeReceiver(id);
        if (c.getStatus() == null || c.getStatus() != 0) {
            throw BizException.of(1005, "这条申请已经处理过了");
        }
        contactMapper.update(null, Wrappers.<Contact>lambdaUpdate()
                .eq(Contact::getId, id)
                .eq(Contact::getStatus, (short) 0)
                .set(Contact::getStatus, (short) 2)
                .set(Contact::getUpdateBy, Authz.uid()));
    }

    /** 删除好友：任一方都能删，删的是同一条记录 */
    public void remove(Long id) {
        Contact c = mustBeParty(id);
        contactMapper.deleteById(c.getId());
    }

    /** 改备注：只有发起方能改，备注只对他自己有意义 */
    public void updateRemark(Long id, String remark) {
        Contact c = mustBeParty(id);
        if (!c.getUserId().equals(Authz.uid())) {
            throw BizException.of(1003, "备注只有发起方能改");
        }
        contactMapper.update(null, Wrappers.<Contact>lambdaUpdate()
                .eq(Contact::getId, id)
                .set(Contact::getRemark, remark == null || remark.isBlank() ? null : remark.trim())
                .set(Contact::getUpdateBy, Authz.uid()));
    }

    // ---------------- 黑名单 ----------------

    public void block(Long targetId) {
        requireOther(targetId);
        UserBlock b = new UserBlock();
        b.setUserId(Authz.uid());
        b.setBlockedId(targetId);
        b.setIsDeleted((short) 0);
        try {
            blockMapper.insert(b);
        } catch (DuplicateKeyException ignore) {
            // 已经拉黑了
        }
    }

    public void unblock(Long targetId) {
        blockMapper.delete(Wrappers.<UserBlock>lambdaQuery()
                .eq(UserBlock::getUserId, Authz.uid())
                .eq(UserBlock::getBlockedId, targetId));
    }

    /** me 是否被 other 拉黑（other 拉黑了 me） */
    public boolean isBlockedBy(Long other, Long me) {
        Long n = blockMapper.selectCount(Wrappers.<UserBlock>lambdaQuery()
                .eq(UserBlock::getUserId, other)
                .eq(UserBlock::getBlockedId, me));
        return n != null && n > 0;
    }

    /** 私信发送前的检查：收件人是否拉黑了发件人 */
    public void assertCanMessage(Long fromId, Long toId) {
        if (isBlockedBy(toId, fromId)) {
            throw BizException.of(1003, "对方不接收你的消息");
        }
    }

    // ---------------- 主页 ----------------

    public UserProfileVo profile(Long userId) {
        User u = userMapper.selectById(userId);
        if (u == null) {
            throw BizException.of(1004, "这个人不在了");
        }
        long uid = Authz.uid();
        UserProfileVo vo = new UserProfileVo();
        vo.setUserId(u.getId());
        vo.setNickName(u.getNickName());
        vo.setAvatar(u.getAvatar());
        vo.setCampusDept(u.getCampusDept());
        vo.setGrade(u.getGrade());
        vo.setBio(u.getBio());
        vo.setSelf(uid == userId);

        Long done = postMapper.selectCount(Wrappers.<Post>lambdaQuery()
                .eq(Post::getUserId, userId).eq(Post::getStatus, (short) 2));
        vo.setDoneCount(done == null ? 0 : done);
        vo.setFollowerCount(countFollowers(userId));
        vo.setFollowingCount(countFollowing(userId));

        if (!vo.isSelf()) {
            Long f = followMapper.selectCount(Wrappers.<Follow>lambdaQuery()
                    .eq(Follow::getFollowerId, uid).eq(Follow::getFolloweeId, userId));
            vo.setFollowing(f != null && f > 0);
            vo.setBlocked(isBlockedBy(uid, userId));
            vo.setBlockedBy(isBlockedBy(userId, uid));
            vo.setContactStatus(contactStatus(uid, userId));
        }
        return vo;
    }

    // ---------------- 内部 ----------------

    private Short contactStatus(long me, long other) {
        Contact out = contactMapper.selectOne(Wrappers.<Contact>lambdaQuery()
                .eq(Contact::getUserId, me).eq(Contact::getContactId, other));
        if (out != null) {
            return out.getStatus();
        }
        Contact in = contactMapper.selectOne(Wrappers.<Contact>lambdaQuery()
                .eq(Contact::getUserId, other).eq(Contact::getContactId, me));
        if (in != null) {
            // 对方申请我：待通过对我而言是「我需要处理」，用 2 表示，避免和「我已申请」混淆
            return in.getStatus() != null && in.getStatus() == 0 ? (short) 2 : in.getStatus();
        }
        return null;
    }

    private long countFollowers(Long userId) {
        Long n = followMapper.selectCount(Wrappers.<Follow>lambdaQuery().eq(Follow::getFolloweeId, userId));
        return n == null ? 0 : n;
    }

    private long countFollowing(Long userId) {
        Long n = followMapper.selectCount(Wrappers.<Follow>lambdaQuery().eq(Follow::getFollowerId, userId));
        return n == null ? 0 : n;
    }

    private void requireOther(Long targetId) {
        if (targetId == null) {
            throw BizException.of(1001, "缺少对方");
        }
        if (targetId == Authz.uid()) {
            throw BizException.of(1001, "不能对自己做这个");
        }
        if (userMapper.selectById(targetId) == null) {
            throw BizException.of(1004, "这个人不在了");
        }
    }

    private Contact mustBeReceiver(Long id) {
        Contact c = contactMapper.selectById(id);
        if (c == null) {
            throw BizException.of(1004, "这条申请不在了");
        }
        if (!c.getContactId().equals(Authz.uid())) {
            throw BizException.of(1003, "只有收到申请的人能处理");
        }
        return c;
    }

    private Contact mustBeParty(Long id) {
        Contact c = contactMapper.selectById(id);
        if (c == null) {
            throw BizException.of(1004, "这条记录不在了");
        }
        long uid = Authz.uid();
        if (!c.getUserId().equals(uid) && !c.getContactId().equals(uid)) {
            throw BizException.of(1003, "跟你没关系");
        }
        return c;
    }

    private List<ContactVo> followToVo(List<Follow> rows, boolean outgoing) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> peers = rows.stream()
                .map(f -> outgoing ? f.getFolloweeId() : f.getFollowerId())
                .distinct().toList();
        Map<Long, User> users = userMapper.selectBatchIds(peers).stream()
                .collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));
        List<ContactVo> out = new ArrayList<>();
        for (Follow f : rows) {
            Long peerId = outgoing ? f.getFolloweeId() : f.getFollowerId();
            User u = users.get(peerId);
            ContactVo vo = new ContactVo();
            vo.setId(f.getId());
            vo.setPeerId(peerId);
            vo.setPeerNick(u == null ? "同学" : u.getNickName());
            vo.setPeerAvatar(u == null ? null : u.getAvatar());
            vo.setDirection(outgoing ? "out" : "in");
            vo.setCreateTime(f.getCreateTime());
            out.add(vo);
        }
        return out;
    }

    private List<ContactVo> toVo(List<Contact> rows, long me) {        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> peers = rows.stream()
                .map(c -> c.getUserId().equals(me) ? c.getContactId() : c.getUserId())
                .distinct().toList();
        Map<Long, User> users = userMapper.selectBatchIds(peers).stream()
                .collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));
        List<ContactVo> out = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (Contact c : rows) {
            boolean outgoing = c.getUserId().equals(me);
            Long peerId = outgoing ? c.getContactId() : c.getUserId();
            if (!seen.add(peerId)) {
                continue;
            }
            User u = users.get(peerId);
            ContactVo vo = new ContactVo();
            vo.setId(c.getId());
            vo.setPeerId(peerId);
            vo.setPeerNick(u == null ? "同学" : u.getNickName());
            vo.setPeerAvatar(u == null ? null : u.getAvatar());
            vo.setRemark(c.getRemark());
            vo.setStatus(c.getStatus());
            vo.setDirection(outgoing ? "out" : "in");
            vo.setCreateTime(c.getCreateTime());
            out.add(vo);
        }
        return out;
    }
}

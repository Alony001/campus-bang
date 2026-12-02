package com.campus.bang.org;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.bang.common.Authz;
import com.campus.bang.common.BizException;
import com.campus.bang.org.dto.OrgBo;
import com.campus.bang.org.mapper.OrgMapper;
import com.campus.bang.org.mapper.OrgMemberMapper;
import com.campus.bang.org.vo.OrgVo;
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
 * 组织：班级 / 课程 / 社团。
 *
 * 三条边界，都是为了不把它做成 OA：
 * 1. **只有负责人能审核与改名**，没有「多级管理员」；
 * 2. **负责人不能退出自己的组织** —— 退了就没人管，要转让或解散；
 * 3. **圈内帖不出圈**：`b_post.org_id` 不为空的帖子不进广场与搜索，只有成员在组织页看得到。
 */
@Service
@RequiredArgsConstructor
public class OrgService {

    private final OrgMapper orgMapper;
    private final OrgMemberMapper memberMapper;
    private final UserMapper userMapper;

    @Transactional
    public Long create(OrgBo bo) {
        long uid = Authz.uid();
        Org org = new Org();
        org.setName(bo.getName().trim());
        org.setOrgType(bo.getOrgType());
        org.setIntro(bo.getIntro());
        org.setOwnerId(uid);
        org.setJoinType(bo.getJoinType() == null ? (short) 0 : bo.getJoinType());
        org.setMemberCount(1);
        org.setIsDeleted((short) 0);
        try {
            orgMapper.insert(org);
        } catch (DuplicateKeyException e) {
            throw BizException.of(1001, "同类型下已经有同名组织了");
        }

        OrgMember m = new OrgMember();
        m.setOrgId(org.getId());
        m.setUserId(uid);
        m.setRole((short) 1);
        m.setStatus((short) 1);
        m.setIsDeleted((short) 0);
        memberMapper.insert(m);
        return org.getId();
    }

    /** 负责人改资料。只有负责人能改 —— 没有「多级管理员」 */
    public void update(Long id, OrgBo bo) {
        Org org = mustOwner(id);
        int affected = orgMapper.update(null, Wrappers.<Org>lambdaUpdate()
                .eq(Org::getId, org.getId())
                .set(Org::getName, bo.getName().trim())
                .set(Org::getIntro, bo.getIntro())
                .set(Org::getJoinType, bo.getJoinType() == null ? (short) 0 : bo.getJoinType())
                .set(Org::getUpdateBy, Authz.uid()));
        if (affected == 0) {
            throw BizException.of(1004, "这个组织不在了");
        }
    }

    public List<OrgVo> list(String type) {
        List<Org> orgs = orgMapper.selectList(Wrappers.<Org>lambdaQuery()
                .eq(type != null && !type.isBlank(), Org::getOrgType, type)
                .orderByDesc(Org::getMemberCount)
                .orderByDesc(Org::getCreateTime));
        return toVo(orgs);
    }

    /** 我加入的组织（含待审核，前端标出来） */
    public List<OrgVo> mine() {
        List<OrgMember> rows = memberMapper.selectList(Wrappers.<OrgMember>lambdaQuery()
                .eq(OrgMember::getUserId, Authz.uid()));
        if (rows.isEmpty()) {
            return List.of();
        }
        List<Long> ids = rows.stream().map(OrgMember::getOrgId).toList();
        List<Org> orgs = orgMapper.selectBatchIds(ids);
        return toVo(orgs);
    }

    public OrgVo detail(Long id) {
        Org org = orgMapper.selectById(id);
        if (org == null) {
            throw BizException.of(1004, "这个组织不在了");
        }
        return toVo(List.of(org)).get(0);
    }

    @Transactional
    public Map<String, Object> join(Long id) {
        Org org = orgMapper.selectById(id);
        if (org == null) {
            throw BizException.of(1004, "这个组织不在了");
        }
        long uid = Authz.uid();
        OrgMember exists = memberMapper.selectOne(Wrappers.<OrgMember>lambdaQuery()
                .eq(OrgMember::getOrgId, id).eq(OrgMember::getUserId, uid));
        if (exists != null) {
            throw BizException.of(1005, exists.getStatus() == 0 ? "已经申请过了，等负责人审核" : "你已经在里面了");
        }
        short status = org.getJoinType() != null && org.getJoinType() == 1 ? (short) 0 : (short) 1;

        OrgMember m = new OrgMember();
        m.setOrgId(id);
        m.setUserId(uid);
        m.setRole((short) 0);
        m.setStatus(status);
        m.setIsDeleted((short) 0);
        try {
            memberMapper.insert(m);
        } catch (DuplicateKeyException e) {
            throw BizException.of(1005, "已经申请过了");
        }
        if (status == 1) {
            orgMapper.update(null, Wrappers.<Org>lambdaUpdate()
                    .eq(Org::getId, id)
                    .setSql("member_count = member_count + 1"));
        }

        Map<String, Object> out = new HashMap<>();
        out.put("myStatus", status);
        out.put("pending", status == 0);
        out.put("message", status == 1 ? "已加入" : "已申请，等负责人审核");
        return out;
    }

    /** 退出。负责人不能退自己的组织 —— 退了就没人管，要转让或解散 */
    @Transactional
    public void leave(Long id) {
        Org org = orgMapper.selectById(id);
        if (org == null) {
            throw BizException.of(1004, "这个组织不在了");
        }
        if (org.getOwnerId() != null && org.getOwnerId() == Authz.uid()) {
            throw BizException.of(1005, "你是负责人，不能退出自己的组织");
        }
        OrgMember m = memberMapper.selectOne(Wrappers.<OrgMember>lambdaQuery()
                .eq(OrgMember::getOrgId, id).eq(OrgMember::getUserId, Authz.uid()));
        if (m == null) {
            throw BizException.of(1005, "你还没加入");
        }
        if (memberMapper.deleteById(m.getId()) > 0 && m.getStatus() != null && m.getStatus() == 1) {
            orgMapper.update(null, Wrappers.<Org>lambdaUpdate()
                    .eq(Org::getId, id)
                    .setSql("member_count = GREATEST(member_count - 1, 0)"));
        }
    }

    /** 成员列表。负责人能看到待审核的人，其他人只看到已通过的 */
    public List<Map<String, Object>> members(Long id) {
        boolean owner = isOwner(id, Authz.uid());
        List<OrgMember> rows = memberMapper.selectList(Wrappers.<OrgMember>lambdaQuery()
                .eq(OrgMember::getOrgId, id)
                .eq(!owner, OrgMember::getStatus, (short) 1)
                .orderByAsc(OrgMember::getStatus)
                .orderByAsc(OrgMember::getRole)
                .orderByAsc(OrgMember::getCreateTime));
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, User> users = userMapper.selectBatchIds(rows.stream().map(OrgMember::getUserId).distinct().toList())
                .stream().collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));
        List<Map<String, Object>> out = new ArrayList<>();
        for (OrgMember m : rows) {
            User u = users.get(m.getUserId());
            Map<String, Object> item = new HashMap<>();
            item.put("userId", m.getUserId());
            item.put("nickName", u == null ? "同学" : u.getNickName());
            item.put("avatar", u == null ? null : u.getAvatar());
            item.put("role", m.getRole());
            item.put("status", m.getStatus());
            out.add(item);
        }
        return out;
    }

    /** 审核。approve=false 时直接删记录，不保留「被拒绝」状态 —— 拒绝了还能再申请 */
    @Transactional
    public void review(Long orgId, Long userId, boolean approve) {
        mustOwner(orgId);
        OrgMember m = memberMapper.selectOne(Wrappers.<OrgMember>lambdaQuery()
                .eq(OrgMember::getOrgId, orgId).eq(OrgMember::getUserId, userId));
        if (m == null) {
            throw BizException.of(1004, "这条申请不在了");
        }
        if (m.getStatus() == null || m.getStatus() != 0) {
            throw BizException.of(1005, "这条申请已经处理过了");
        }
        if (approve) {
            memberMapper.update(null, Wrappers.<OrgMember>lambdaUpdate()
                    .eq(OrgMember::getId, m.getId())
                    .eq(OrgMember::getStatus, (short) 0)
                    .set(OrgMember::getStatus, (short) 1)
                    .set(OrgMember::getUpdateBy, Authz.uid()));
            orgMapper.update(null, Wrappers.<Org>lambdaUpdate()
                    .eq(Org::getId, orgId)
                    .setSql("member_count = member_count + 1"));
        } else {
            memberMapper.deleteById(m.getId());
        }
    }

    // ---------------- 给帖子用的 ----------------

    /** 是不是已通过的成员。圈内帖的读写都靠它把关 */
    public boolean isMember(Long orgId, Long userId) {
        if (orgId == null || userId == null) {
            return false;
        }
        Long n = memberMapper.selectCount(Wrappers.<OrgMember>lambdaQuery()
                .eq(OrgMember::getOrgId, orgId)
                .eq(OrgMember::getUserId, userId)
                .eq(OrgMember::getStatus, (short) 1));
        return n != null && n > 0;
    }

    public void assertMember(Long orgId, Long userId) {
        if (!isMember(orgId, userId)) {
            throw BizException.of(1003, "这是圈内帖，加入组织后才能看");
        }
    }

    public boolean isOwner(Long orgId, Long userId) {
        Org org = orgMapper.selectById(orgId);
        return org != null && org.getOwnerId() != null && org.getOwnerId().equals(userId);
    }

    private Org mustOwner(Long orgId) {
        Org org = orgMapper.selectById(orgId);
        if (org == null) {
            throw BizException.of(1004, "这个组织不在了");
        }
        if (org.getOwnerId() == null || !org.getOwnerId().equals(Authz.uid())) {
            throw BizException.of(1003, "只有负责人能做这个");
        }
        return org;
    }

    private List<OrgVo> toVo(List<Org> orgs) {
        if (orgs.isEmpty()) {
            return List.of();
        }
        long uid = Authz.uid();
        Map<Long, OrgMember> mine = memberMapper.selectList(Wrappers.<OrgMember>lambdaQuery()
                        .eq(OrgMember::getUserId, uid))
                .stream().collect(Collectors.toMap(OrgMember::getOrgId, m -> m, (a, b) -> a));
        Map<Long, String> ownerNicks = userMapper.selectBatchIds(
                        orgs.stream().map(Org::getOwnerId).distinct().toList())
                .stream().collect(Collectors.toMap(User::getId, User::getNickName));

        List<OrgVo> out = new ArrayList<>();
        for (Org o : orgs) {
            OrgVo vo = new OrgVo();
            vo.setId(o.getId());
            vo.setName(o.getName());
            vo.setOrgType(o.getOrgType());
            vo.setOrgTypeLabel(typeLabel(o.getOrgType()));
            vo.setIntro(o.getIntro());
            vo.setOwnerId(o.getOwnerId());
            vo.setOwnerNick(ownerNicks.getOrDefault(o.getOwnerId(), "同学"));
            vo.setJoinType(o.getJoinType());
            vo.setMemberCount(o.getMemberCount());
            OrgMember m = mine.get(o.getId());
            if (m != null) {
                vo.setMyStatus(m.getStatus());
                vo.setMyRole(m.getRole());
            }
            if (o.getOwnerId() != null && o.getOwnerId() == uid) {
                Long pending = memberMapper.selectCount(Wrappers.<OrgMember>lambdaQuery()
                        .eq(OrgMember::getOrgId, o.getId())
                        .eq(OrgMember::getStatus, (short) 0));
                vo.setPendingCount(pending == null ? 0 : pending.intValue());
            }
            out.add(vo);
        }
        return out;
    }

    static String typeLabel(String type) {
        if (type == null) {
            return "组织";
        }
        return switch (type) {
            case "class" -> "班级";
            case "course" -> "课程";
            case "club" -> "社团";
            default -> type;
        };
    }
}

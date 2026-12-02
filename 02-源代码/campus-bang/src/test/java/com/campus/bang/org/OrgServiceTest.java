package com.campus.bang.org;

import cn.dev33.satoken.stp.StpUtil;
import com.campus.bang.TableMeta;
import com.campus.bang.common.BizException;
import com.campus.bang.org.dto.OrgBo;
import com.campus.bang.org.mapper.OrgMapper;
import com.campus.bang.org.mapper.OrgMemberMapper;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.dao.DuplicateKeyException;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/**
 * 组织。三条边界必须有测试守着：
 * 负责人不能退自己的组织、需审核的组织不能直接进、圈内帖只有成员能看。
 */
class OrgServiceTest {

    private final OrgMapper orgMapper = mock(OrgMapper.class);
    private final OrgMemberMapper memberMapper = mock(OrgMemberMapper.class);
    private final UserMapper userMapper = mock(UserMapper.class);
    private final OrgService service = new OrgService(orgMapper, memberMapper, userMapper);

    private MockedStatic<StpUtil> auth;

    @BeforeAll
    static void initMeta() {
        TableMeta.init(Org.class, OrgMember.class, User.class);
    }

    @BeforeEach
    void login() {
        auth = mockStatic(StpUtil.class);
        auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
    }

    @AfterEach
    void close() {
        auth.close();
    }

    private static Org org(long id, long ownerId, short joinType) {
        Org o = new Org();
        o.setId(id);
        o.setName("羽毛球社");
        o.setOrgType("club");
        o.setOwnerId(ownerId);
        o.setJoinType(joinType);
        o.setMemberCount(3);
        return o;
    }

    @Test
    void creatingAnOrgMakesYouItsOwnerMember() {
        when(orgMapper.insert(any(Org.class))).thenAnswer(inv -> {
            ((Org) inv.getArgument(0)).setId(11L);
            return 1;
        });
        when(memberMapper.insert(any(OrgMember.class))).thenReturn(1);

        OrgBo bo = new OrgBo();
        bo.setName("羽毛球社");
        bo.setOrgType("club");
        assertEquals(11L, service.create(bo));

        var captor = org.mockito.ArgumentCaptor.forClass(OrgMember.class);
        verify(memberMapper).insert(captor.capture());
        assertEquals((short) 1, captor.getValue().getRole(), "创建人自动成为管理员");
        assertEquals((short) 1, captor.getValue().getStatus(), "创建人直接已通过");
    }

    @Test
    void duplicateOrgNameIsRejected() {
        when(orgMapper.insert(any(Org.class))).thenThrow(new DuplicateKeyException("uk_org_name"));
        OrgBo bo = new OrgBo();
        bo.setName("羽毛球社");
        bo.setOrgType("club");
        assertEquals(1001, assertThrows(BizException.class, () -> service.create(bo)).getCode());
    }

    @Test
    void ownerCannotLeaveOwnOrg() {
        when(orgMapper.selectById(1L)).thenReturn(org(1L, 7L, (short) 0));
        BizException e = assertThrows(BizException.class, () -> service.leave(1L));
        assertEquals(1005, e.getCode());
        assertTrue(e.getMessage().contains("负责人"));
    }

    @Test
    void joiningAnOpenOrgIsImmediate() {
        when(orgMapper.selectById(1L)).thenReturn(org(1L, 9L, (short) 0));
        when(memberMapper.selectOne(any())).thenReturn(null);
        when(memberMapper.insert(any(OrgMember.class))).thenReturn(1);
        when(orgMapper.update(isNull(), any())).thenReturn(1);

        Map<String, Object> out = service.join(1L);
        assertEquals((short) 1, out.get("myStatus"));
        assertEquals(false, out.get("pending"));
    }

    @Test
    void joiningAReviewOrgWaitsForApproval() {
        when(orgMapper.selectById(1L)).thenReturn(org(1L, 9L, (short) 1));
        when(memberMapper.selectOne(any())).thenReturn(null);
        when(memberMapper.insert(any(OrgMember.class))).thenReturn(1);

        Map<String, Object> out = service.join(1L);
        assertEquals((short) 0, out.get("myStatus"));
        assertEquals(true, out.get("pending"));
        // 待审核不该增加成员数
        verify(orgMapper, never()).update(isNull(), any());
    }

    @Test
    void joiningTwiceIsRejected() {
        when(orgMapper.selectById(1L)).thenReturn(org(1L, 9L, (short) 0));
        OrgMember existing = new OrgMember();
        existing.setStatus((short) 1);
        when(memberMapper.selectOne(any())).thenReturn(existing);
        assertEquals(1005, assertThrows(BizException.class, () -> service.join(1L)).getCode());
    }

    @Test
    void onlyOwnerCanReview() {
        when(orgMapper.selectById(1L)).thenReturn(org(1L, 9L, (short) 1));
        assertEquals(1003, assertThrows(BizException.class,
                () -> service.review(1L, 5L, true)).getCode());
        verify(memberMapper, never()).update(isNull(), any());
    }

    @Test
    void approvingIncrementsMemberCount() {
        when(orgMapper.selectById(1L)).thenReturn(org(1L, 7L, (short) 1));
        OrgMember pending = new OrgMember();
        pending.setId(3L);
        pending.setStatus((short) 0);
        when(memberMapper.selectOne(any())).thenReturn(pending);
        when(memberMapper.update(isNull(), any())).thenReturn(1);
        when(orgMapper.update(isNull(), any())).thenReturn(1);

        service.review(1L, 5L, true);
        verify(orgMapper).update(isNull(), any());
    }

    @Test
    void rejectingDeletesTheRequestSoTheyCanApplyAgain() {
        when(orgMapper.selectById(1L)).thenReturn(org(1L, 7L, (short) 1));
        OrgMember pending = new OrgMember();
        pending.setId(3L);
        pending.setStatus((short) 0);
        when(memberMapper.selectOne(any())).thenReturn(pending);

        service.review(1L, 5L, false);
        verify(memberMapper).deleteById(3L);
        verify(orgMapper, never()).update(isNull(), any());
    }

    @Test
    void nonMemberCannotReadOrgPosts() {
        when(memberMapper.selectCount(any())).thenReturn(0L);
        assertFalse(service.isMember(1L, 7L));
        assertEquals(1003, assertThrows(BizException.class,
                () -> service.assertMember(1L, 7L)).getCode());
    }

    @Test
    void memberPassesTheGate() {
        when(memberMapper.selectCount(any())).thenReturn(1L);
        assertTrue(service.isMember(1L, 7L));
        assertDoesNotThrow(() -> service.assertMember(1L, 7L));
    }

    @Test
    void typeLabelsAreReadable() {
        assertEquals("班级", OrgService.typeLabel("class"));
        assertEquals("课程", OrgService.typeLabel("course"));
        assertEquals("社团", OrgService.typeLabel("club"));
        assertEquals("组织", OrgService.typeLabel(null));
    }

    @Test
    void memberListHidesPendingFromNonOwner() {
        when(orgMapper.selectById(1L)).thenReturn(org(1L, 9L, (short) 1));
        OrgMember m = new OrgMember();
        m.setOrgId(1L);
        m.setUserId(5L);
        m.setStatus((short) 1);
        m.setRole((short) 0);
        when(memberMapper.selectList(any())).thenReturn(List.of(m));
        User u = new User();
        u.setId(5L);
        u.setNickName("赵一鸣");
        when(userMapper.selectBatchIds(any())).thenReturn(List.of(u));

        List<Map<String, Object>> list = service.members(1L);
        assertEquals(1, list.size());
        assertEquals("赵一鸣", list.get(0).get("nickName"));
    }
}

package com.campus.bang.tool;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.bang.common.Authz;
import com.campus.bang.common.BizException;
import com.campus.bang.tool.dto.DeadlineBo;
import com.campus.bang.tool.mapper.DeadlineMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 作业与 DDL 提醒。
 *
 * 倒计时在服务端算：客户端时钟不准时，「还剩 3 小时」这种结论不能由浏览器给。
 * 排序规则：未完成在前，同组内按截止时间升序 —— 最急的永远在第一行。
 */
@Service
@RequiredArgsConstructor
public class DeadlineService {

    private final DeadlineMapper deadlineMapper;

    public List<Deadline> list(Short done) {
        List<Deadline> list = deadlineMapper.selectList(Wrappers.<Deadline>lambdaQuery()
                .eq(Deadline::getUserId, Authz.uid())
                .eq(done != null, Deadline::getDone, done)
                .orderByAsc(Deadline::getDone)
                .orderByAsc(Deadline::getDueAt));
        LocalDateTime now = LocalDateTime.now();
        list.forEach(d -> fill(d, now));
        return list;
    }

    /** 首页倒计时：只取未完成、按截止时间最近的几条 */
    public List<Deadline> upcoming(int limit) {
        int size = Math.min(Math.max(limit, 1), 20);
        List<Deadline> list = deadlineMapper.selectList(Wrappers.<Deadline>lambdaQuery()
                .eq(Deadline::getUserId, Authz.uid())
                .eq(Deadline::getDone, (short) 0)
                .orderByAsc(Deadline::getDueAt)
                .last("limit " + size));
        LocalDateTime now = LocalDateTime.now();
        list.forEach(d -> fill(d, now));
        return list;
    }

    public Long create(DeadlineBo bo) {
        Deadline d = new Deadline();
        d.setUserId(Authz.uid());
        apply(d, bo);
        d.setIsDeleted((short) 0);
        deadlineMapper.insert(d);
        return d.getId();
    }

    public void update(Long id, DeadlineBo bo) {
        mustOwn(id);
        int affected = deadlineMapper.update(null, Wrappers.<Deadline>lambdaUpdate()
                .eq(Deadline::getId, id)
                .eq(Deadline::getUserId, Authz.uid())
                .set(Deadline::getTitle, bo.getTitle().trim())
                .set(Deadline::getCourseName, bo.getCourseName())
                .set(Deadline::getDueAt, bo.getDueAt())
                .set(Deadline::getRemindAt, bo.getRemindAt())
                .set(Deadline::getDone, bo.getDone() == null ? (short) 0 : bo.getDone())
                .set(Deadline::getRefPostId, bo.getRefPostId())
                .set(Deadline::getUpdateBy, Authz.uid()));
        if (affected == 0) {
            throw BizException.of(1004, "这条提醒已经不在了");
        }
    }

    public void toggleDone(Long id, Short done) {
        mustOwn(id);
        short v = done == null ? 0 : done;
        if (v != 0 && v != 1) {
            throw BizException.of(1001, "完成状态只能是 0 或 1");
        }
        int affected = deadlineMapper.update(null, Wrappers.<Deadline>lambdaUpdate()
                .eq(Deadline::getId, id)
                .eq(Deadline::getUserId, Authz.uid())
                .set(Deadline::getDone, v)
                .set(Deadline::getUpdateBy, Authz.uid()));
        if (affected == 0) {
            throw BizException.of(1004, "这条提醒已经不在了");
        }
    }

    public void delete(Long id) {
        mustOwn(id);
        deadlineMapper.deleteById(id);
    }

    private void apply(Deadline d, DeadlineBo bo) {
        d.setTitle(bo.getTitle().trim());
        d.setCourseName(bo.getCourseName() == null || bo.getCourseName().isBlank()
                ? null : bo.getCourseName().trim());
        d.setDueAt(bo.getDueAt());
        d.setRemindAt(bo.getRemindAt());
        d.setDone(bo.getDone() == null ? (short) 0 : bo.getDone());
        d.setRefPostId(bo.getRefPostId());
    }

    /** 填倒计时。已完成的不再算「过期」，否则历史清单会一片红 */
    static void fill(Deadline d, LocalDateTime now) {
        if (d.getDueAt() == null) {
            d.setRemainHours(null);
            d.setOverdue(false);
            return;
        }
        long hours = Duration.between(now, d.getDueAt()).toHours();
        d.setRemainHours(hours);
        d.setOverdue(d.getDone() == null || d.getDone() == 0 ? hours < 0 : false);
    }

    private Deadline mustOwn(Long id) {
        Deadline d = deadlineMapper.selectById(id);
        if (d == null) {
            throw BizException.of(1004, "这条提醒已经不在了");
        }
        if (!d.getUserId().equals(Authz.uid())) {
            throw BizException.of(1003, "这不是你的提醒");
        }
        return d;
    }
}

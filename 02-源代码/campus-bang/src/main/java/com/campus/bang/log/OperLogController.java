package com.campus.bang.log;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campus.bang.common.BizException;
import com.campus.bang.common.PageResult;
import com.campus.bang.common.R;
import com.campus.bang.log.mapper.OperLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/logs")
@RequiredArgsConstructor
public class OperLogController {

    private final OperLogMapper operLogMapper;

    /** 只有管理员能看操作日志 */
    @GetMapping
    public R<PageResult<OperLog>> page(@RequestParam(required = false) String title,
                                       @RequestParam(defaultValue = "1") long page,
                                       @RequestParam(defaultValue = "20") long size) {
        Object role = StpUtil.getSession().get("role");
        boolean admin = role instanceof Number n && n.intValue() == 1;
        if (!admin) {
            throw BizException.of(1003, "只有管理员能看日志");
        }

        var qw = Wrappers.<OperLog>lambdaQuery();
        if (StringUtils.hasText(title)) {
            qw.like(OperLog::getTitle, title);
        }
        qw.orderByDesc(OperLog::getOperTime);

        long safeSize = Math.min(Math.max(size, 1), 100);
        Page<OperLog> result = operLogMapper.selectPage(new Page<>(Math.max(page, 1), safeSize), qw);
        return R.ok(PageResult.of(result.getRecords(), result.getTotal(), page, safeSize));
    }
}

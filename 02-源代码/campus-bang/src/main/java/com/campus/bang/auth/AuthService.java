package com.campus.bang.auth;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.bang.auth.dto.LoginBody;
import com.campus.bang.auth.dto.ProfileBody;
import com.campus.bang.auth.dto.RegisterBody;
import com.campus.bang.auth.vo.LoginVo;
import com.campus.bang.common.BizException;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserMapper userMapper;
    private final BCryptPasswordEncoder passwordEncoder;
    private final com.campus.bang.guard.LoginGuard loginGuard;
    private final com.campus.bang.guard.RateLimiter rateLimiter;
    private final com.campus.bang.media.MediaService mediaService;

    /**
     * 同 IP 每小时允许注册的账号数。
     * 写死 10 会让「一个班在同一间机房注册」直接失败，也让自动化测试互相踩。
     * 生产按实际场景调小，测试/演示环境可以调大。
     */
    @org.springframework.beans.factory.annotation.Value("${campus.guard.register-per-hour:10}")
    private int registerPerHour = 10;

    /** 不带 IP 的重载：给单元测试与内部调用用，跳过 IP 维度锁定 */
    public LoginVo login(LoginBody body) {
        return login(body, null);
    }

    public LoginVo login(LoginBody body, String ip) {
        // 先查锁定，再验密码。锁定期内连「密码对不对」都不告诉
        loginGuard.check(body.getUserName(), ip);

        User user = userMapper.selectOne(
                Wrappers.<User>lambdaQuery().eq(User::getUserName, body.getUserName()));

        // 不区分「账号不存在」与「密码错」，避免探测账号
        if (user == null || !passwordEncoder.matches(body.getPassword(), user.getPassword())) {
            loginGuard.onFail(body.getUserName(), ip);
            throw BizException.of(2002, "账号或密码不对");
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw BizException.of(2003, "账号已被封禁");
        }
        loginGuard.onSuccess(body.getUserName());

        // is-concurrent=false：新登录会挤掉旧会话
        StpUtil.login(user.getId());
        // 角色与昵称放进会话：角色用于资源级权限判断，昵称用于操作日志
        StpUtil.getSession().set("role", user.getRole());
        StpUtil.getSession().set("nick", user.getNickName());

        // 登录只写登录时间，不能用早前读取的用户快照覆盖新角色或封禁状态。
        User loginTime = new User();
        loginTime.setId(user.getId());
        loginTime.setLastLoginAt(LocalDateTime.now());
        userMapper.updateById(loginTime);

        return new LoginVo(StpUtil.getTokenValue(), user.getId(), user.getUserName(),
                user.getNickName(), user.getRole(), user.getAuthStatus());
    }

    @Transactional
    public Long register(RegisterBody body) {
        return register(body, null);
    }

    @Transactional
    public Long register(RegisterBody body, String ip) {
        PasswordPolicy.check(body.getPassword(), body.getUserName());
        // 注册也要限流：不设准入不等于让人批量造号
        if (ip != null && !ip.isBlank()) {
            rateLimiter.check("register:" + ip, registerPerHour, 3600);
        }
        Long exists = userMapper.selectCount(
                Wrappers.<User>lambdaQuery().eq(User::getUserName, body.getUserName()));
        if (exists != null && exists > 0) {
            throw BizException.of(2001, "这个账号已经有人用了");
        }

        User user = new User();
        user.setUserName(body.getUserName());
        user.setNickName(body.getNickName());
        user.setPassword(passwordEncoder.encode(body.getPassword()));
        user.setEmail(body.getEmail());
        user.setCampusDept(body.getCampusDept());
        user.setGrade(body.getGrade());
        user.setAuthStatus((short) 0);
        user.setSmartAssist((short) 1);
        user.setRole((short) 0);
        user.setStatus((short) 1);
        user.setIsDeleted((short) 0);
        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException e) {
            // 并发注册时先查后插会漏过检查，由唯一索引兜底；
            // 不能让它落到兜底异常处理变成 5000。
            throw BizException.of(2001, "这个账号或邮箱已经有人用了");
        }

        return user.getId();
    }

    public User me() {
        long uid = StpUtil.getLoginIdAsLong();
        User user = userMapper.selectById(uid);
        if (user == null) {
            throw BizException.of(1004, "用户不存在");
        }
        return user;
    }

    /**
     * 改自己的资料。只更新资料字段，账号/角色/认证状态/密码一律不动。
     * 昵称同步进会话，否则操作日志里还是旧昵称。
     */
    @Transactional
    public User updateProfile(ProfileBody body) {
        long uid = StpUtil.getLoginIdAsLong();
        User exists = userMapper.selectById(uid);
        if (exists == null) {
            throw BizException.of(1004, "用户不存在");
        }

        User update = new User();
        update.setId(uid);
        update.setNickName(body.getNickName().trim());
        update.setAvatar(body.getAvatar());
        update.setCampusDept(body.getCampusDept());
        update.setGrade(body.getGrade());
        update.setBio(body.getBio());
        if (body.getSmartAssist() != null) {
            short v = body.getSmartAssist();
            if (v != 0 && v != 1) {
                throw BizException.of(1001, "开关值只能是 0 或 1");
            }
            update.setSmartAssist(v);
        }
        update.setUpdateBy(uid);
        userMapper.updateById(update);
        // 头像要能被别人看到：把它从「仅上传者」改为公开
        mediaService.bindAvatar(body.getAvatar(), uid);

        StpUtil.getSession().set("nick", update.getNickName());
        return me();
    }
}

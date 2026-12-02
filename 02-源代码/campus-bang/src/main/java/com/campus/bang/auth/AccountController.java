package com.campus.bang.auth;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.bang.comment.Comment;
import com.campus.bang.comment.mapper.CommentMapper;
import com.campus.bang.common.Authz;
import com.campus.bang.common.BizException;
import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import com.campus.bang.post.Post;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 账号自助：数据导出、注销、下线所有设备。
 *
 * 注销采取「匿名化 + 逻辑删除」，不物理删行：
 * 帖子与评论仍挂在原 user_id 上（外键要求），但作者显示为「已注销用户」，
 * 账号、昵称、邮箱、密码全部替换，旧会话立即失效。
 * 这样既满足「删号」，也不破坏别人帖子里已有的对话上下文。
 */
@RestController
@RequestMapping("/api/account")
@RequiredArgsConstructor
public class AccountController {

    private final UserMapper userMapper;
    private final PostMapper postMapper;
    private final CommentMapper commentMapper;
    private final BCryptPasswordEncoder passwordEncoder;

    /** 导出本人数据（JSON）。不含他人信息，不含密码哈希 */
    @GetMapping("/export")
    public R<Map<String, Object>> export() {
        long uid = Authz.uid();
        User user = userMapper.selectById(uid);
        if (user == null) {
            throw BizException.of(1004, "用户不存在");
        }
        List<Post> posts = postMapper.selectList(Wrappers.<Post>lambdaQuery()
                .eq(Post::getUserId, uid).orderByDesc(Post::getCreateTime));
        List<Comment> comments = commentMapper.selectList(Wrappers.<Comment>lambdaQuery()
                .eq(Comment::getUserId, uid).orderByDesc(Comment::getCreateTime));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("exportedAt", LocalDateTime.now().toString());
        out.put("account", Map.of(
                "id", user.getId(),
                "userName", user.getUserName(),
                "nickName", user.getNickName(),
                "email", user.getEmail() == null ? "" : user.getEmail(),
                "campusDept", user.getCampusDept() == null ? "" : user.getCampusDept(),
                "grade", user.getGrade() == null ? 0 : user.getGrade(),
                "createdAt", user.getCreateTime() == null ? "" : user.getCreateTime().toString()));
        out.put("posts", posts.stream().map(p -> Map.of(
                "id", p.getId(), "board", p.getBoardCode(), "title", p.getTitle(),
                "status", p.getStatus(), "createdAt", String.valueOf(p.getCreateTime()))).toList());
        out.put("comments", comments.stream().map(c -> Map.of(
                "id", c.getId(), "postId", c.getPostId(), "content", c.getContent(),
                "createdAt", String.valueOf(c.getCreateTime()))).toList());
        return R.ok(out);
    }

    /** 注销账号：必须验密码，防止别人拿着已登录的浏览器一键删号 */
    @Log(title = "注销账号", businessType = 3)
    @DeleteMapping
    public R<Void> delete(@RequestParam String password) {
        long uid = Authz.uid();
        User user = userMapper.selectById(uid);
        if (user == null) {
            throw BizException.of(1004, "用户不存在");
        }
        if (user.getRole() != null && user.getRole() == 1) {
            throw BizException.of(1003, "管理员账号不能自助注销，请先移交权限");
        }
        if (!passwordEncoder.matches(password, user.getPassword())) {
            throw BizException.of(2002, "密码不对");
        }
        String scrambled = UUID.randomUUID().toString().replace("-", "");
        userMapper.update(null, Wrappers.<User>lambdaUpdate()
                .eq(User::getId, uid)
                .set(User::getNickName, "已注销用户")
                .set(User::getUserName, "deleted_" + uid + "_" + scrambled.substring(0, 6))
                .set(User::getEmail, null)
                .set(User::getAvatar, null)
                .set(User::getBio, null)
                .set(User::getCampusDept, null)
                .set(User::getPassword, passwordEncoder.encode(scrambled))
                .set(User::getStatus, (short) 0)
                .set(User::getIsDeleted, (short) 1)
                .set(User::getUpdateBy, uid));
        StpUtil.logout(uid);
        return R.ok();
    }

    /** 下线所有设备：改完密码或怀疑泄露时用 */
    @Log(title = "下线所有设备", businessType = 3)
    @PostMapping("/logout-all")
    public R<Void> logoutAll() {
        long uid = Authz.uid();
        StpUtil.logout(uid);
        return R.ok();
    }
}

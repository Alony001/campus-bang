package com.campus.bang.auth;

import cn.dev33.satoken.annotation.SaIgnore;
import cn.dev33.satoken.stp.StpUtil;
import com.campus.bang.auth.dto.LoginBody;
import com.campus.bang.auth.dto.ProfileBody;
import com.campus.bang.auth.dto.RegisterBody;
import com.campus.bang.auth.vo.LoginVo;
import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import com.campus.bang.user.User;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @SaIgnore
    @Log(title = "注册", businessType = 1)
    @PostMapping("/register")
    public R<Long> register(@Valid @RequestBody RegisterBody body,
                            jakarta.servlet.http.HttpServletRequest request) {
        return R.ok(authService.register(body, clientIp(request)));
    }

    @SaIgnore
    @Log(title = "登录", businessType = 4)
    @PostMapping("/login")
    public R<LoginVo> login(@Valid @RequestBody LoginBody body,
                            jakarta.servlet.http.HttpServletRequest request,
                            jakarta.servlet.http.HttpServletResponse response) {
        LoginVo vo = authService.login(body, clientIp(request));
        // 页面里的 <img> 发不出 Authorization 头，图片鉴权靠这个 HttpOnly Cookie。
        // 只用于 GET 读取，不参与写操作，因此不引入 CSRF 面。
        response.addHeader("Set-Cookie", org.springframework.http.ResponseCookie
                .from("campus_media", vo.getToken())
                .httpOnly(true).path("/").sameSite("Lax")
                .maxAge(java.time.Duration.ofDays(30))
                .secure(request.isSecure()).build().toString());
        return R.ok(vo);
    }

    /** 取真实来源 IP。走反向代理时优先取 X-Forwarded-For 的第一段。 */
    private static String clientIp(jakarta.servlet.http.HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            return (comma > 0 ? forwarded.substring(0, comma) : forwarded).trim();
        }
        String real = request.getHeader("X-Real-IP");
        if (real != null && !real.isBlank()) {
            return real.trim();
        }
        return request.getRemoteAddr();
    }

    @PostMapping("/logout")
    public R<Void> logout(jakarta.servlet.http.HttpServletResponse response) {
        StpUtil.logout();
        response.addHeader("Set-Cookie", org.springframework.http.ResponseCookie
                .from("campus_media", "").httpOnly(true).path("/").sameSite("Lax")
                .maxAge(0).build().toString());
        return R.ok();
    }

    @GetMapping("/me")
    public R<User> me() {
        return R.ok(authService.me());
    }

    /** 改自己的资料与智能辅助开关 */
    @Log(title = "个人资料", businessType = 2)
    @PutMapping("/profile")
    public R<User> updateProfile(@Valid @RequestBody ProfileBody body) {
        return R.ok(authService.updateProfile(body));
    }
}

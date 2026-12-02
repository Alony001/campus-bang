package com.campus.bang.common;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.stp.StpUtil;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import com.campus.bang.report.AppealController;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class SaTokenConfig implements WebMvcConfigurer {

    private final UserMapper userMapper;

    /**
     * 登录校验拦截器。只拦 /api/**，静态页面不拦。
     * 登录、注册、ping 放行；其余接口未登录返回 1002。
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handle -> StpUtil.checkLogin()))
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/auth/login", "/api/auth/register", "/api/ping");
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if (!(handler instanceof HandlerMethod method)) return true;
                Object loginId = StpUtil.getLoginIdDefaultNull();
                if (loginId == null) return true;
                User user = userMapper.selectById(Long.valueOf(loginId.toString()));
                if (user != null && user.getStatus() != null && user.getStatus() == 1) {
                    StpUtil.getSession().set("role", user.getRole());
                    return true;
                }
                // 仅保留已签发会话的申诉和退出能力；其他功能均停用。
                if (user != null && AppealController.class.isAssignableFrom(method.getBeanType())
                        && (method.getMethod().getName().equals("appeal") || method.getMethod().getName().equals("penalties"))) return true;
                if (request.getRequestURI().equals(request.getContextPath() + "/api/auth/logout")) return true;
                throw BizException.of(4001, "账号已被封禁，只能查看处置或提交申诉");
            }
        }).addPathPatterns("/api/**")
                .excludePathPatterns("/api/auth/login", "/api/auth/register", "/api/ping",
                        "/api/health", "/api/ops/**");
    }

    @Bean
    public BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}

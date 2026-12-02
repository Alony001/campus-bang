package com.campus.bang.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 全站安全响应头。
 *
 * 只加「不会误伤页面」的几项：
 * - nosniff：禁止浏览器猜类型（上传的图被当 HTML 执行是经典问题）
 * - DENY：本站页面不允许被第三方 iframe 嵌套（防点击劫持）
 * - Referrer-Policy：跨站只带 origin，链接里的路径不外泄
 * - Permissions-Policy：关掉不需要的硬件权限
 * - HSTS：仅在 HTTPS 请求上设置，本地 http 调试不受影响
 *
 * 没有全站 CSP：18 个页面都用内联脚本，硬上 CSP 会全站白屏。
 * 要上 CSP 必须先做 nonce/hash 改造，这一步记在 OPERATIONS.md 的待办里。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityHeadersFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
        response.setHeader("Permissions-Policy", "geolocation=(), microphone=(), camera=()");
        response.setHeader("Cross-Origin-Resource-Policy", "same-origin");
        if (request.isSecure()) {
            response.setHeader("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
        }
        chain.doFilter(request, response);
    }
}

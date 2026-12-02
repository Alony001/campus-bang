package com.campus.bang.ops;

import cn.dev33.satoken.annotation.SaIgnore;
import com.campus.bang.common.Authz;
import com.campus.bang.common.R;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import javax.sql.DataSource;
import java.sql.Connection;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * 运维与契约接口：健康检查、前端错误上报、运行时接口清单。
 *
 * 为什么自己写而不用 actuator / springdoc：
 * 本项目坚持「一个 jar、零新增依赖」。健康检查只需要「进程活着 + 数据库连得上」，
 * 接口清单只需要「有哪些路由」，两者各几十行，比引入两套自动配置更可控。
 * 代价是没有指标历史与图表 —— 这部分交给外部监控，见 OPERATIONS.md。
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class OpsController {

    private static final Instant STARTED = Instant.now();

    private final DataSource dataSource;

    @Autowired(required = false)
    private RequestMappingHandlerMapping handlerMapping;

    @Value("${spring.application.name:campus-bang}")
    private String appName;

    /** 健康检查：不查业务表，只验证连接可用，避免被健康检查打挂数据库 */
    @SaIgnore
    @GetMapping("/api/health")
    public R<Map<String, Object>> health() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "up");
        out.put("app", appName);
        out.put("uptimeSeconds", Duration.between(STARTED, Instant.now()).toSeconds());
        out.put("database", databaseUp() ? "up" : "down");
        return R.ok(out);
    }

    private boolean databaseUp() {
        try (Connection conn = dataSource.getConnection()) {
            return conn.isValid(2);
        } catch (Exception e) {
            log.warn("健康检查：数据库不可用 {}", e.getMessage());
            return false;
        }
    }

    /**
     * 前端错误上报。只收摘要，不收页面内容与用户输入；
     * 匿名也允许上报（未登录时的脚本错误同样需要看到）。
     */
    @SaIgnore
    @PostMapping("/api/ops/client-errors")
    public R<Void> clientError(@RequestBody Map<String, Object> body) {
        String message = clip(body.get("message"));
        String source = clip(body.get("source"));
        String page = clip(body.get("page"));
        String stack = clip(body.get("stack"));
        log.warn("前端错误 page={} source={} message={} stack={}", page, source, message, stack);
        return R.ok();
    }

    private static String clip(Object value) {
        if (value == null) {
            return "";
        }
        String text = String.valueOf(value).replaceAll("[\\r\\n\\t]+", " ");
        return text.length() > 300 ? text.substring(0, 300) + "…" : text;
    }

    /** 运行时接口清单，可直接喂给 Apifox / Postman 做契约比对 */
    @GetMapping("/api/openapi.json")
    public R<Map<String, Object>> openapi() {
        Authz.requireAdmin();
        Map<String, Map<String, Object>> paths = new TreeMap<>();
        if (handlerMapping != null) {
            for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
                RequestMappingInfo info = entry.getKey();
                HandlerMethod handler = entry.getValue();
                Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
                List<String> verbs = methods.isEmpty()
                        ? List.of("GET", "POST", "PUT", "DELETE") : methods.stream().map(Enum::name).toList();
                for (String pattern : info.getPatternValues()) {
                    Map<String, Object> byVerb = paths.computeIfAbsent(pattern, k -> new TreeMap<>());
                    for (String verb : verbs) {
                        Map<String, Object> op = new LinkedHashMap<>();
                        op.put("operationId", handler.getBeanType().getSimpleName() + "." + handler.getMethod().getName());
                        op.put("tag", handler.getBeanType().getSimpleName().replace("Controller", ""));
                        byVerb.put(verb, op);
                    }
                }
            }
        }
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("openapi", "3.0.0");
        doc.put("info", Map.of("title", appName, "version", "1.0.0"));
        doc.put("paths", paths);
        doc.put("count", paths.size());
        return R.ok(doc);
    }
}

package com.campus.bang.log;

import cn.dev33.satoken.stp.StpUtil;
import com.campus.bang.log.mapper.OperLogMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class LogAspect {

    private final OperLogMapper operLogMapper;
    private final ObjectMapper objectMapper;

    /** 这些字段按名称递归打码，不依赖字段值的 JSON 转义形式。 */
    private static final Set<String> SENSITIVE = Set.of(
            "password", "oldpassword", "newpassword", "token", "email", "emailcode", "invitecode");
    private static final String SERIALIZATION_FAILED = "\"[日志序列化失败]\"";

    @Around("@annotation(logAnno)")
    public Object around(ProceedingJoinPoint pjp, Log logAnno) throws Throwable {
        long start = System.currentTimeMillis();
        Object result = null;
        Throwable error = null;
        try {
            result = pjp.proceed();
            return result;
        } catch (Throwable t) {
            error = t;
            throw t;
        } finally {
            try {
                record(pjp, logAnno, result, error, (int) (System.currentTimeMillis() - start));
            } catch (Exception e) {
                // 记日志失败不能影响业务
                log.warn("写操作日志失败，异常类型={}", e.getClass().getName());
            }
        }
    }

    private void record(ProceedingJoinPoint pjp, Log logAnno,
                        Object result, Throwable error, int cost) {
        OperLog entry = new OperLog();
        entry.setTitle(logAnno.title());
        entry.setBusinessType((short) logAnno.businessType());
        entry.setMethod(pjp.getSignature().getDeclaringTypeName() + "." + pjp.getSignature().getName());
        entry.setOperTime(LocalDateTime.now());
        entry.setStatus(error == null ? (short) 0 : (short) 1);
        if (error != null) {
            entry.setErrorMsg(truncate(error.getClass().getName(), 2000));
        }

        try {
            if (StpUtil.isLogin()) {
                entry.setOperUserId(StpUtil.getLoginIdAsLong());
                Object nick = StpUtil.getSession().get("nick");
                entry.setOperName(nick == null ? null : String.valueOf(nick));
            }
        } catch (Exception ignore) {
            // 未登录场景（比如登录接口本身）
        }

        HttpServletRequest req = currentRequest();
        if (req != null) {
            entry.setRequestMethod(req.getMethod());
            entry.setOperUrl(truncate(req.getRequestURI(), 255));
            entry.setOperIp(truncate(clientIp(req), 128));
        }

        entry.setOperParam(truncate(toJson(argsOf(pjp)), 2000));
        entry.setJsonResult(truncate(toJson(result), 2000));

        operLogMapper.insert(entry);
    }

    /**
     * 过滤掉 Servlet 对象和文件，只留业务参数。
     *
     * ServletResponse 必须排除：Jackson 序列化它时会调用 getWriter()/getOutputStream()，
     * 一旦调用，响应就被标记为「已写」，真正的返回值再也写不出去
     * —— 表现为 500 且响应体为空。这个坑是加了 Set-Cookie 参数之后踩到的。
     */
    private List<Object> argsOf(ProceedingJoinPoint pjp) {
        List<Object> out = new ArrayList<>();
        for (Object a : pjp.getArgs()) {
            if (a == null) {
                continue;
            }
            if (a instanceof HttpServletRequest || a instanceof jakarta.servlet.ServletResponse
                    || a instanceof MultipartFile) {
                continue;
            }
            out.add(a);
        }
        return out;
    }

    private String toJson(Object o) {
        if (o == null) {
            return "";
        }
        try {
            JsonNode json = objectMapper.valueToTree(o);
            mask(json);
            return objectMapper.writeValueAsString(json);
        } catch (Exception e) {
            return SERIALIZATION_FAILED;
        }
    }

    private void mask(JsonNode json) {
        if (json.isObject()) {
            ObjectNode object = (ObjectNode) json;
            var fields = object.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                if (SENSITIVE.contains(field.getKey().toLowerCase(Locale.ROOT))) {
                    object.put(field.getKey(), "***");
                } else {
                    mask(field.getValue());
                }
            }
        } else if (json.isArray()) {
            json.forEach(this::mask);
        }
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    private HttpServletRequest currentRequest() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes sra) {
            return sra.getRequest();
        }
        return null;
    }

    private String clientIp(HttpServletRequest req) {
        String ip = req.getHeader("X-Forwarded-For");
        if (ip != null && !ip.isBlank()) {
            return ip.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }
}

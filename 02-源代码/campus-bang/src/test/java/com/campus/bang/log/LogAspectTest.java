package com.campus.bang.log;

import cn.dev33.satoken.stp.StpUtil;
import com.campus.bang.log.mapper.OperLogMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class LogAspectTest {

    private final OperLogMapper mapper = mock(OperLogMapper.class);
    private final ObjectMapper json = new ObjectMapper();
    private final Log annotation = mock(Log.class);

    @Test
    void masksEscapedSecretsAndNestedArraysWithoutChangingBusinessValues() throws Throwable {
        String secret = "前缀\"反斜杠\\换行\n秘密尾部";
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("PASSWORD", secret);
        payload.put("nested", List.of(Map.of("oldPassword", secret,
                "newPassword", Map.of("value", secret),
                "TOKEN", List.of(secret),
                "emailCode", 123456,
                "inviteCode", secret)));
        payload.put("ordinary", "正常的\"引号\\斜杠\n文本");
        payload.put("email", "student@example.test");
        ProceedingJoinPoint pjp = invocation(new Object[]{payload}, payload);

        try (var auth = mockStatic(StpUtil.class)) {
            assertSame(payload, new LogAspect(mapper, json).around(pjp, annotation));
        }

        OperLog entry = loggedEntry();
        JsonNode request = json.readTree(entry.getOperParam()).get(0);
        JsonNode response = json.readTree(entry.getJsonResult());
        for (JsonNode logged : List.of(request, response)) {
            assertEquals("***", logged.get("PASSWORD").asText());
            assertEquals("***", logged.get("email").asText());
            JsonNode nested = logged.get("nested").get(0);
            for (String field : List.of("oldPassword", "newPassword", "TOKEN", "emailCode", "inviteCode")) {
                assertEquals("***", nested.get(field).asText());
            }
            assertEquals(payload.get("ordinary"), logged.get("ordinary").asText());
        }
        assertFalse(entry.getOperParam().contains("秘密尾部"));
        assertFalse(entry.getJsonResult().contains("秘密尾部"));
        assertEquals(secret, payload.get("PASSWORD"));
        assertNull(entry.getErrorMsg());
    }

    @Test
    void serializationFailureUsesFixedPlaceholderAndNeverCallsToString() throws Throwable {
        AtomicBoolean toStringCalled = new AtomicBoolean();
        BrokenPayload broken = new BrokenPayload(toStringCalled);
        ProceedingJoinPoint pjp = invocation(new Object[]{broken}, broken);

        try (var auth = mockStatic(StpUtil.class)) {
            assertSame(broken, new LogAspect(mapper, json).around(pjp, annotation));
        }

        OperLog entry = loggedEntry();
        assertEquals("[日志序列化失败]", json.readTree(entry.getOperParam()).asText());
        assertEquals(entry.getOperParam(), entry.getJsonResult());
        assertFalse(toStringCalled.get());
        assertFalse(entry.getOperParam().contains("不应泄露的密码"));
    }

    @Test
    void finalJsonEncodingFailureAlsoUsesFixedPlaceholder() throws Throwable {
        ObjectMapper failing = spy(new ObjectMapper());
        doThrow(new IllegalArgumentException("不应泄露的密码"))
                .when(failing).writeValueAsString(any());
        ProceedingJoinPoint pjp = invocation(new Object[]{Map.of("password", "秘密")}, Map.of("token", "秘密"));

        try (var auth = mockStatic(StpUtil.class)) {
            new LogAspect(mapper, failing).around(pjp, annotation);
        }

        OperLog entry = loggedEntry();
        assertEquals("\"[日志序列化失败]\"", entry.getOperParam());
        assertEquals(entry.getOperParam(), entry.getJsonResult());
    }

    @Test
    void recordsOnlyExceptionClassAndRethrowsOriginalBusinessException() throws Throwable {
        IllegalArgumentException failure = new IllegalArgumentException("password=不应泄露的密码");
        ProceedingJoinPoint pjp = invocation(new Object[]{Map.of("password", "秘密")}, null);
        when(pjp.proceed()).thenThrow(failure);

        try (var auth = mockStatic(StpUtil.class)) {
            assertSame(failure, assertThrows(IllegalArgumentException.class,
                    () -> new LogAspect(mapper, json).around(pjp, annotation)));
        }

        OperLog entry = loggedEntry();
        assertEquals(IllegalArgumentException.class.getName(), entry.getErrorMsg());
        assertEquals((short) 1, entry.getStatus());
        assertFalse(entry.getErrorMsg().contains("密码"));
    }

    @Test
    void failedLogInsertDoesNotChangeSuccessfulBusinessResult() throws Throwable {
        Object result = Map.of("id", 7);
        ProceedingJoinPoint pjp = invocation(new Object[0], result);
        doThrow(new IllegalStateException("数据库错误中可能有密码")).when(mapper).insert(any(OperLog.class));

        try (var auth = mockStatic(StpUtil.class)) {
            assertSame(result, new LogAspect(mapper, json).around(pjp, annotation));
        }
        verify(mapper).insert(any(OperLog.class));
    }

    @Test
    void failedLogInsertDoesNotReplaceOriginalBusinessException() throws Throwable {
        IllegalArgumentException failure = new IllegalArgumentException("业务异常中可能有密码");
        ProceedingJoinPoint pjp = invocation(new Object[0], null);
        when(pjp.proceed()).thenThrow(failure);
        doThrow(new IllegalStateException("数据库异常中可能有密码")).when(mapper).insert(any(OperLog.class));

        try (var auth = mockStatic(StpUtil.class)) {
            assertSame(failure, assertThrows(IllegalArgumentException.class,
                    () -> new LogAspect(mapper, json).around(pjp, annotation)));
        }
    }

    private ProceedingJoinPoint invocation(Object[] args, Object result) throws Throwable {
        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        Signature signature = mock(Signature.class);
        when(signature.getDeclaringTypeName()).thenReturn("RegressionController");
        when(signature.getName()).thenReturn("execute");
        when(pjp.getSignature()).thenReturn(signature);
        when(pjp.getArgs()).thenReturn(args);
        when(pjp.proceed()).thenReturn(result);
        when(annotation.title()).thenReturn("回归测试");
        return pjp;
    }

    private OperLog loggedEntry() {
        ArgumentCaptor<OperLog> captor = ArgumentCaptor.forClass(OperLog.class);
        verify(mapper).insert(captor.capture());
        return captor.getValue();
    }

    public static final class BrokenPayload {
        private final AtomicBoolean toStringCalled;

        BrokenPayload(AtomicBoolean toStringCalled) {
            this.toStringCalled = toStringCalled;
        }

        public String getPassword() {
            throw new IllegalArgumentException("不应泄露的密码");
        }

        @Override
        public String toString() {
            toStringCalled.set(true);
            return "password=不应泄露的密码";
        }
    }
}

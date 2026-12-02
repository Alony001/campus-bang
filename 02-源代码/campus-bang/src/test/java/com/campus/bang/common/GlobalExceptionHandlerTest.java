package com.campus.bang.common;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

import static org.junit.jupiter.api.Assertions.*;

class GlobalExceptionHandlerTest {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void privateConversationDenialIsHttpForbidden() {
        var response = handler.handleBiz(BizException.of(4001, "没有权限"));
        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertEquals(4001, response.getBody().getCode());
    }

    @Test
    void businessServerFailureIsNotHttpSuccess() {
        var response = handler.handleBiz(BizException.of(5000, "失败"));
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertEquals(5000, response.getBody().getCode());
    }

    /**
     * 账号类错误不能落在 default 分支变成 HTTP 200 ——
     * 客户端只认状态码时会把「账号被封」当成登录成功。
     */
    @Test
    void accountFailuresUseRealHttpStatus() {
        assertEquals(HttpStatus.UNAUTHORIZED,
                handler.handleBiz(BizException.of(2002, "账号或密码不对")).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN,
                handler.handleBiz(BizException.of(2003, "账号已被封禁")).getStatusCode());
        assertEquals(HttpStatus.CONFLICT,
                handler.handleBiz(BizException.of(2001, "账号已被占用")).getStatusCode());
    }

    @Test
    void malformedNumericInputHasSafeBadRequestResponse() throws Exception {
        var result = handler.handleMalformedInput(new NumberFormatException("secret-input"));
        assertEquals(1001, result.getCode());
        assertFalse(result.getMessage().contains("secret-input"));
        var annotation = GlobalExceptionHandler.class
                .getMethod("handleMalformedInput", Exception.class).getAnnotation(ResponseStatus.class);
        assertEquals(HttpStatus.BAD_REQUEST, annotation.value());
    }
}

package com.campus.bang.common;

import lombok.Getter;

/**
 * 业务异常。code 用《接口清单》的错误码，例如 1003 无权操作、2001 用户已存在。
 */
@Getter
public class BizException extends RuntimeException {

    private final int code;

    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    public static BizException of(int code, String message) {
        return new BizException(code, message);
    }
}

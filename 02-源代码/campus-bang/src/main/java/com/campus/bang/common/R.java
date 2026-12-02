package com.campus.bang.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/**
 * 统一响应体。code=0 成功，非 0 见《接口清单》第三节错误码表。
 *
 * data 强制序列化：全局配置是 non_null（避免一堆空字段），但 data 被省掉时
 * 前端分不清「没有数据」和「字段不存在」。所以这里单独标 ALWAYS，
 * 无数据时明确返回 null —— 例如没有启用广告素材时 /api/ads 返回 data: null。
 */
@Data
public class R<T> {

    private int code;
    private String message;

    @JsonInclude(JsonInclude.Include.ALWAYS)
    private T data;

    public static <T> R<T> ok() {
        return ok(null);
    }

    public static <T> R<T> ok(T data) {
        R<T> r = new R<>();
        r.code = 0;
        r.message = "ok";
        r.data = data;
        return r;
    }

    public static <T> R<T> fail(int code, String message) {
        R<T> r = new R<>();
        r.code = code;
        r.message = message;
        return r;
    }
}

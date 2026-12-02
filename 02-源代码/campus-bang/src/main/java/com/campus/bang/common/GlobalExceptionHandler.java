package com.campus.bang.common;

import cn.dev33.satoken.exception.NotLoginException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** 未登录 / 会话失效：1002 */
    @ExceptionHandler(NotLoginException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public R<Void> handleNotLogin(NotLoginException e) {
        return R.fail(1002, "未登录或会话已失效");
    }

    /**
     * 业务异常：code 原样返回，同时把 HTTP 状态码置位，
     * 与《接口清单》「统一响应体」一节的约定一致。
     */
    @ExceptionHandler(BizException.class)
    public ResponseEntity<R<Void>> handleBiz(BizException e) {
        HttpStatus status = switch (e.getCode()) {
            case 1001 -> HttpStatus.BAD_REQUEST;
            case 1002, 2002 -> HttpStatus.UNAUTHORIZED;
            case 1003, 2003, 4001 -> HttpStatus.FORBIDDEN;
            case 1004 -> HttpStatus.NOT_FOUND;
            case 2001 -> HttpStatus.CONFLICT;
            case 2005, 2006, 3002 -> HttpStatus.TOO_MANY_REQUESTS;
            case 3001 -> HttpStatus.BAD_REQUEST;
            case 5000 -> HttpStatus.INTERNAL_SERVER_ERROR;
            default -> HttpStatus.OK;
        };
        return ResponseEntity.status(status).body(R.fail(e.getCode(), e.getMessage()));
    }

    /** 参数校验失败：1001 */
    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public R<Void> handleValid(BindException e) {
        FieldError first = e.getBindingResult().getFieldError();
        String msg = first == null ? "参数不合法" : first.getDefaultMessage();
        return R.fail(1001, msg);
    }

    /** 非法 JSON、路径/查询参数及 Map 中的数字输入统一返回客户端参数错误。 */
    @ExceptionHandler({org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class,
            org.springframework.web.multipart.support.MissingServletRequestPartException.class,
            NumberFormatException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public R<Void> handleMalformedInput(Exception e) {
        return R.fail(1001, "参数格式不正确");
    }

    /** 上传超限：Spring 在进 Controller 之前就会抛，这里接住给个能看懂的提示 */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public R<Void> handleTooLarge(MaxUploadSizeExceededException e) {
        return R.fail(1001, "图片不能超过 5MB");
    }

    /**
     * 路径不存在：必须给 404，不能落到下面的兜底变成 500。
     * 静态资源找不到时 Spring 6.1+ 抛 NoResourceFoundException，
     * 不单独接住的话，访问一个拼错的地址会显示「服务器开小差了」——
     * 那是把「你走错门」说成「屋里着火了」。
     */
    @ExceptionHandler({org.springframework.web.servlet.resource.NoResourceFoundException.class,
            org.springframework.web.servlet.NoHandlerFoundException.class})
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public R<Void> handleNotFound(Exception e) {
        return R.fail(1004, "接口或页面不存在");
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public R<Void> handleOther(Exception e) {
        log.error("未处理异常", e);
        return R.fail(5000, "服务器开小差了，请稍后再试");
    }
}

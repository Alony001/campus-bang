package com.campus.bang.tool.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 教务同步入参。
 *
 * password 只在内存里活一次：调用方用完立即置空，不写日志（LogAspect 会把它打码）、
 * 不落库、不进缓存。这是「一次性导入，不留凭据」的实现方式。
 */
@Data
public class SyncBo {

    @NotBlank(message = "填一下教务账号")
    @Size(max = 64, message = "账号最多 64 字")
    private String userName;

    @NotBlank(message = "填一下教务密码")
    @Size(max = 64, message = "密码最多 64 字")
    private String password;

    /** 可选：覆盖策略里配的适配器 */
    @Size(max = 64, message = "适配器标识最多 64 字")
    private String adapterCode;
}

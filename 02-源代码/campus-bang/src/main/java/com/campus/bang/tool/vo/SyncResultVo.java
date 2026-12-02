package com.campus.bang.tool.vo;

import lombok.Data;

import java.time.LocalDateTime;

/** 同步结果。不返回任何凭据，也不返回原始响应 */
@Data
public class SyncResultVo {

    private int count;
    private String adapterCode;
    private String adapterName;

    /** 是否为演示适配器。为 true 时界面必须标注「演示数据」 */
    private boolean mock;

    private LocalDateTime syncedAt;
    private String message;
}

package com.campus.bang.log;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sys_oper_log")
public class OperLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String title;
    private Short businessType;
    private String method;
    private String requestMethod;
    private Long operUserId;
    private String operName;
    private String operUrl;
    private String operIp;

    /** 请求参数，密码字段已脱敏 */
    private String operParam;

    private String jsonResult;

    /** 0 成功 1 失败 */
    private Short status;

    private String errorMsg;
    private LocalDateTime operTime;
}

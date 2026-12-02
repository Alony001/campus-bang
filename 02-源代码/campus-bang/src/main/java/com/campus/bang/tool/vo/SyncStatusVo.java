package com.campus.bang.tool.vo;

import lombok.Data;

/**
 * 课表同步能力状态。前端据此决定显示哪些入口。
 *
 * 只有两个条件同时成立才给用：
 * 1. 准入开关是 L1（管理员在后台放开）；
 * 2. 注册表里有一个 available() 的适配器。
 * 缺一个就不显示入口 —— 这是「后台没开放权限就不给用」的落点。
 */
@Data
public class SyncStatusVo {

    /** 0 L0 关闭 1 L1 已授权 */
    private Short policyLevel;

    /** 是否有可用的同步适配器 */
    private boolean canSync;

    /** 当前适配器标识与名字，没有则为空 */
    private String adapterCode;
    private String adapterName;

    /** 是否演示适配器：true 时界面必须标注「演示数据」 */
    private boolean mock;

    /** 给用户看的一句话，说明为什么能同步或不能 */
    private String message;
}

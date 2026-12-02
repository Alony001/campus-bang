package com.campus.bang.tool;

import com.campus.bang.tool.dto.TimetableBo;

import java.util.List;

/**
 * 课表同步适配器。
 *
 * <b>这是一个接口，不是一个实现。</b>交付包里只有 {@link MockCampusProvider}（内置演示数据，
 * 不连接任何网络），真实适配器由运营方在**获得学校书面授权**后自行编写并注册。
 *
 * 为什么不内置真实实现：用学生个人账号登录学校信息系统批量取数，属于未授权访问，
 * 且要经手他人的教务密码。这两件事的风险不对称 —— 省下用户填 12 个格子，
 * 换来的是学校系统被侵入和密码泄露的责任。详见《合规说明-01》第 1.1 节。
 *
 * 实现方必须遵守的四条（写在这里，因为接口是唯一的约定点）：
 * <ol>
 *   <li>不得把 userName / password 写入任何持久化介质（数据库、日志、缓存、临时文件）；</li>
 *   <li>遇到验证码立即中止并抛 {@link ProviderUnavailableException}，不尝试绕过；</li>
 *   <li>只取当前登录人自己的课表，不批量拉取他人数据；</li>
 *   <li>单次请求超时不超过 15 秒，不重试、不轮询 —— 循环重试会把用户账号试到被锁。</li>
 * </ol>
 */
public interface TimetableProvider {

    /** 适配器标识，与 b_timetable_policy.adapter_code 对应 */
    String code();

    /** 给人看的名字，会显示在同步入口旁边 */
    String displayName();

    /** 是否可用。返回 false 时同步入口不出现，接口返回 1005 */
    boolean available();

    /**
     * 一次性取课表。
     *
     * @param userName   用户自己的教务账号（仅本次调用有效）
     * @param password   用户自己的教务密码（仅本次调用有效，调用方用完即置空）
     * @param schoolName 学校名，用于多校适配
     * @return 解析后的课表条目，不返回任何凭据
     * @throws ProviderUnavailableException 验证码、密码错、页面改版、校园网限制等一律中止
     */
    List<TimetableBo> fetch(String userName, String password, String schoolName);

    /** 同步失败。消息会原样给用户看，所以要写人话，不要堆栈 */
    class ProviderUnavailableException extends RuntimeException {
        public ProviderUnavailableException(String message) {
            super(message);
        }
    }
}

package com.campus.bang.tool;

import com.campus.bang.tool.dto.TimetableBo;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 内置演示适配器。
 *
 * <b>它不连接任何网络，也不读取任何真实教务系统。</b>返回的是按账号确定性生成的示例课表，
 * 用途只有一个：把「授权 → 同步 → 入库 → 撤销」这条链路演示完整，
 * 让真实适配器接入时只需要写一个类，不用改流程。
 *
 * 与《产品蓝图》第九节「外部接口模拟：教务、支付等第三方以 mock 服务替代，只用于联调」
 * 一致。界面上会明确标注「演示适配器」，不伪装成真实同步。
 *
 * 默认开启，便于演示；生产环境把 campus.timetable.mock-enabled 设为 false 即可关闭。
 */
@Component
public class MockCampusProvider implements TimetableProvider {

    /** 演示用课程池，按账号哈希取偏移，保证同一账号每次拿到同一份 */
    private static final String[][] POOL = {
            {"数据结构", "王建国", "教三 201", "1", "1", "2"},
            {"计算机网络", "张丽", "教三 305", "2", "3", "4"},
            {"操作系统", "李强", "教二 108", "3", "5", "6"},
            {"数据库原理", "周敏", "教二 210", "4", "1", "2"},
            {"软件工程", "吴涛", "教三 401", "5", "3", "4"},
            {"大学英语", "Lucy", "外语楼 102", "1", "5", "6"},
            {"高等数学", "郑海", "教一 301", "3", "1", "2"},
            {"体育（羽毛球）", "陈刚", "体育馆", "5", "7", "8"}
    };

    private final boolean enabled;

    public MockCampusProvider(@Value("${campus.timetable.mock-enabled:true}") boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    public String code() {
        return "mock";
    }

    @Override
    public String displayName() {
        return "内置演示适配器（不连接任何教务系统）";
    }

    @Override
    public boolean available() {
        return enabled;
    }

    /**
     * 确定性生成 4 门课。密码在这里**完全用不到** —— 这正是 mock 的意义：
     * 演示链路，但不产生任何凭据使用。
     */
    @Override
    public List<TimetableBo> fetch(String userName, String password, String schoolName) {
        if (!enabled) {
            throw new ProviderUnavailableException("演示适配器已关闭");
        }
        int offset = Math.abs((userName == null ? "" : userName).hashCode()) % POOL.length;
        List<TimetableBo> out = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            String[] row = POOL[(offset + i) % POOL.length];
            TimetableBo bo = new TimetableBo();
            bo.setCourseName(row[0]);
            bo.setTeacher(row[1]);
            bo.setLocation(row[2]);
            bo.setWeekday(Short.parseShort(row[3]));
            bo.setStartSection(Short.parseShort(row[4]));
            bo.setEndSection(Short.parseShort(row[5]));
            bo.setWeekStart((short) 1);
            bo.setWeekEnd((short) 16);
            bo.setWeekType((short) 0);
            bo.setColor((short) (i % 8));
            out.add(bo);
        }
        return out;
    }
}

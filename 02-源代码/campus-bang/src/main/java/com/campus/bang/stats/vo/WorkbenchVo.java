package com.campus.bang.stats.vo;

import com.campus.bang.post.Post;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 学生工作台。
 *
 * 关键取舍：学生要的不是图表。四个模块只有一个用到数字（我的信用），
 * 其余全是列表 —— 打开它是为了办事，不是为了看报表。
 */
@Data
public class WorkbenchVo {

    /** live / done / expired / withdrawn / total */
    private Map<String, Long> myPosts;

    /** 别人发给我还没读的私信数 */
    private long unreadMessages;

    /** 近 7 天别人回复我评论的条数 */
    private long newReplies;

    /** 我提交的、还没处理的举报数 */
    private long pendingReports;

    /** 我收藏的帖子，状态有变化（已办结/已过期/已撤回）的排前面 */
    private List<Post> favorites;

    /** 我的信用 */
    private Credit credit;

    @Data
    public static class Credit {
        private long doneTotal;
        private double avgResponseHours;
        private long reportedTimes;
        /** 一句话结论，避免用户自己解读数字 */
        private String label;
    }
}

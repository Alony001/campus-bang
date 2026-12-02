package com.campus.bang.stats;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.bang.common.Authz;
import com.campus.bang.common.BizException;
import com.campus.bang.common.PageResult;
import com.campus.bang.favorite.FavoriteService;
import com.campus.bang.post.Post;
import com.campus.bang.report.Report;
import com.campus.bang.report.ReportService;
import com.campus.bang.stats.mapper.StatsMapper;
import com.campus.bang.stats.vo.AdminStatsVo;
import com.campus.bang.stats.vo.AuthorStatsVo;
import com.campus.bang.stats.vo.WorkbenchVo;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数据与洞察。
 *
 * 三条设计原则落到代码上：
 * 1. 每张图只回答一个具体问题 —— 所以这里是三个独立方法，不是一套通用图表接口；
 * 2. 数据是活的 —— 全部实时聚合，只有跨 30 天的趋势读 stat_daily 快照，今天实时补算；
 * 3. 空态必须设计 —— 数字为 0 时不抛错，返回 0 和空列表，前端负责引导文案。
 *
 * 缓存 5 分钟，并把「更新于 hh:mm」一起返回：缓存是为了性能，不标时间才是糊弄。
 */
@Service
@RequiredArgsConstructor
public class StatsService {

    private static final long CACHE_TTL_MS = 5 * 60 * 1000L;
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final StatsMapper statsMapper;
    private final FavoriteService favoriteService;
    private final ReportService reportService;

    /** key → 结果 + 计算时间。命中缓存时连 updatedAt 一起复用，不会假装是刚算的 */
    private final Map<String, Cached<?>> cache = new ConcurrentHashMap<>();

    private record Cached<T>(T value, long at, String updatedAt) {
        boolean fresh(long now) {
            return now - at < CACHE_TTL_MS;
        }
    }

    // ---------------- 作者面板 ----------------

    public AuthorStatsVo author() {
        long uid = Authz.uid();
        return cached("author:" + uid, AuthorStatsVo.class, () -> computeAuthor(uid));
    }

    private AuthorStatsVo computeAuthor(long uid) {
        AuthorStatsVo vo = new AuthorStatsVo();

        Map<String, Object> totals = statsMapper.authorTotals(uid);
        Map<String, Object> posts = statsMapper.workbenchPosts(uid);
        long doneTotal = lng(totals, "doneTotal");

        vo.setCards(List.of(
                new AuthorStatsVo.Card("view", "被浏览", lng(totals, "viewTotal"), "所有帖子累计"),
                new AuthorStatsVo.Card("comment", "被回复", lng(totals, "commentTotal"), "别人在你帖子里说的话"),
                new AuthorStatsVo.Card("message", "发出私信", nz(statsMapper.authorMessageCount(uid)), "你主动联系别人"),
                new AuthorStatsVo.Card("done", "办结", doneTotal, "标记已解决的事")));

        // 口径见《数据库设计》第八节：分母 = 已办结 + 已撤回 + 已过期 + 超 7 天仍进行中。
        // 撤回与过期必须进分母，否则「发完不管」会让办结率虚高。
        long denominator = doneTotal + lng(posts, "withdrawn")
                + lng(posts, "expired") + lng(posts, "stale");
        vo.setDoneRate(denominator == 0 ? 0 : round2((double) doneTotal / denominator));
        Double avg = statsMapper.authorAvgResponseHours(uid);
        vo.setAvgResponseHours(round2(avg == null ? 0 : avg));

        LocalDate from = LocalDate.now().minusDays(89);
        List<AuthorStatsVo.DayCount> calendar = new ArrayList<>();
        for (Map<String, Object> row : statsMapper.authorCalendar(uid, from)) {
            calendar.add(new AuthorStatsVo.DayCount(str(row, "date"), lng(row, "count")));
        }
        vo.setCalendar(calendar);

        List<AuthorStatsVo.TopPost> top = new ArrayList<>();
        for (Map<String, Object> row : statsMapper.authorTopPosts(uid, 5)) {
            top.add(new AuthorStatsVo.TopPost(
                    lng(row, "id"), str(row, "title"),
                    (short) lng(row, "status"),
                    lng(row, "viewCount"), lng(row, "commentCount"), lng(row, "score")));
        }
        vo.setTopPosts(top);
        return vo;
    }

    // ---------------- 学生工作台 ----------------

    public WorkbenchVo workbench() {
        long uid = Authz.uid();
        WorkbenchVo vo = new WorkbenchVo();

        Map<String, Object> posts = statsMapper.workbenchPosts(uid);
        Map<String, Long> mine = new LinkedHashMap<>();
        mine.put("live", lng(posts, "live"));
        mine.put("done", lng(posts, "done"));
        mine.put("expired", lng(posts, "expired"));
        mine.put("withdrawn", lng(posts, "withdrawn"));
        mine.put("total", lng(posts, "total"));
        vo.setMyPosts(mine);

        vo.setUnreadMessages(nz(statsMapper.unreadMessages(uid)));
        vo.setNewReplies(nz(statsMapper.repliesToMyComments(uid, LocalDate.now().minusDays(6))));
        vo.setPendingReports(reportService.myPendingCount(uid));

        // 收藏：状态有变化（不在进行中）的置顶 —— 「我惦记的东西还在吗」是唯一的问题
        PageResult<Post> fav = favoriteService.page(1, 50);
        List<Post> ordered = new ArrayList<>(fav.getList());
        ordered.sort(Comparator
                .comparingInt((Post p) -> p.getStatus() != null && p.getStatus() == 1 ? 1 : 0)
                .thenComparing(p -> p.getCreateTime() == null ? LocalDateTime.MIN : p.getCreateTime(),
                        Comparator.reverseOrder()));
        vo.setFavorites(ordered.size() > 5 ? ordered.subList(0, 5) : ordered);

        WorkbenchVo.Credit credit = new WorkbenchVo.Credit();
        credit.setDoneTotal(lng(posts, "done"));
        Double avg = statsMapper.authorAvgResponseHours(uid);
        credit.setAvgResponseHours(round2(avg == null ? 0 : avg));
        long reported = nz(statsMapper.reportedTimes(uid));
        credit.setReportedTimes(reported);
        credit.setLabel(creditLabel(credit.getDoneTotal(), credit.getAvgResponseHours(), reported));
        vo.setCredit(credit);
        return vo;
    }

    /** 一句话结论，别让用户自己解读「响应 3.2 小时」是好还是坏 */
    static String creditLabel(long doneTotal, double avgHours, long reportedTimes) {
        if (reportedTimes > 0) {
            return "有 " + reportedTimes + " 次因举报被处置，注意发帖规范";
        }
        if (doneTotal == 0) {
            return "还没有办结记录，办完一件事会记在这里";
        }
        if (avgHours <= 0) {
            return "已办结 " + doneTotal + " 件，暂无人回应过你的帖子";
        }
        if (avgHours <= 6) {
            return "已办结 " + doneTotal + " 件，平均 " + trim(avgHours) + " 小时就有人回应，响应很快";
        }
        if (avgHours <= 24) {
            return "已办结 " + doneTotal + " 件，平均 " + trim(avgHours) + " 小时有人回应";
        }
        return "已办结 " + doneTotal + " 件，平均 " + trim(avgHours) + " 小时才有人回应，可以写得更具体些";
    }

    // ---------------- 管理员看板 ----------------

    public AdminStatsVo admin(int days) {
        Authz.requireAdmin();
        int range = Math.min(Math.max(days, 7), 30);
        return cached("admin:" + range, AdminStatsVo.class, () -> computeAdmin(range));
    }

    private AdminStatsVo computeAdmin(int range) {
        AdminStatsVo vo = new AdminStatsVo();
        vo.setRangeDays(range);

        LocalDate today = LocalDate.now();
        LocalDateTime todayStart = today.atStartOfDay();
        LocalDateTime tomorrowStart = today.plusDays(1).atStartOfDay();
        LocalDateTime yesterdayStart = today.minusDays(1).atStartOfDay();

        Map<String, Object> todayCount = statsMapper.windowCounters(todayStart, tomorrowStart);
        Map<String, Object> yestCount = statsMapper.windowCounters(yesterdayStart, todayStart);
        long pendingReports = reportService.pendingCount();

        vo.setCards(List.of(
                new AdminStatsVo.Card("posts", "今日发帖", lng(todayCount, "posts"),
                        delta(lng(todayCount, "posts"), lng(yestCount, "posts")), "比昨天"),
                new AdminStatsVo.Card("done", "今日办结", lng(todayCount, "done"),
                        delta(lng(todayCount, "done"), lng(yestCount, "done")), "比昨天"),
                new AdminStatsVo.Card("active", "今日活跃", lng(todayCount, "activeUsers"),
                        delta(lng(todayCount, "activeUsers"), lng(yestCount, "activeUsers")), "发帖或评论过的人"),
                new AdminStatsVo.Card("pending", "待处理举报", pendingReports, null,
                        pendingReports == 0 ? "队列是空的" : "需要处理")));

        // 趋势：昨天及以前读快照，今天实时补算
        List<AdminStatsVo.TrendPoint> trend = new ArrayList<>();
        Map<LocalDate, StatDaily> snaps = new LinkedHashMap<>();
        for (StatDaily d : statsMapper.selectList(Wrappers.<StatDaily>lambdaQuery()
                .ge(StatDaily::getStatDate, today.minusDays(range - 1L))
                .orderByAsc(StatDaily::getStatDate))) {
            snaps.put(d.getStatDate(), d);
        }
        for (int i = range - 1; i >= 0; i--) {
            LocalDate d = today.minusDays(i);
            if (d.equals(today)) {
                trend.add(new AdminStatsVo.TrendPoint(d.toString(),
                        lng(todayCount, "posts"), lng(todayCount, "done"), lng(todayCount, "activeUsers")));
            } else {
                StatDaily s = snaps.get(d);
                trend.add(new AdminStatsVo.TrendPoint(d.toString(),
                        s == null ? 0 : nz(s.getPostCount()),
                        s == null ? 0 : nz(s.getDoneCount()),
                        s == null ? 0 : nz(s.getActiveUserCount())));
            }
        }
        vo.setTrend(trend);

        // 漏斗：发帖 → 被评论 → 被私信 → 办结
        Map<String, Object> f = statsMapper.funnel();
        long posts = lng(f, "posts");
        long commented = lng(f, "commented");
        long contacted = lng(f, "contacted");
        long done = lng(f, "done");
        vo.setFunnel(List.of(
                new AdminStatsVo.FunnelStep("posts", "发帖", posts, 1),
                new AdminStatsVo.FunnelStep("commented", "有人回复", commented, ratio(commented, posts)),
                new AdminStatsVo.FunnelStep("contacted", "转私信", contacted, ratio(contacted, posts)),
                new AdminStatsVo.FunnelStep("done", "办结", done, ratio(done, posts))));

        List<AdminStatsVo.BoardHealth> boards = new ArrayList<>();
        for (Map<String, Object> row : statsMapper.boardHealth()) {
            AdminStatsVo.BoardHealth b = new AdminStatsVo.BoardHealth();
            b.setBoard(str(row, "board"));
            b.setTotal(lng(row, "total"));
            b.setDone(lng(row, "done"));
            b.setDoneRate(ratio(b.getDone(), b.getTotal()));
            b.setAvgHours(round2(dbl(row, "avgHours")));
            boards.add(b);
        }
        vo.setBoards(boards);

        List<AdminStatsVo.HeatCell> heat = new ArrayList<>();
        for (Map<String, Object> row : statsMapper.heatmap(today.minusDays(range - 1L))) {
            AdminStatsVo.HeatCell cell = new AdminStatsVo.HeatCell();
            cell.setDow((int) lng(row, "dow"));
            cell.setHour((int) lng(row, "hour"));
            cell.setCount(lng(row, "count"));
            heat.add(cell);
        }
        vo.setHeatmap(heat);

        vo.setStaleNoReply(statsMapper.staleNoReply(10));
        vo.setPendingReports(reportService.adminPage((short) 0, 1, 10).getList());
        return vo;
    }

    // ---------------- 快照 ----------------

    /**
     * 汇总某一天写进 stat_daily。当天不写 —— 当天数据由接口实时算，
     * 写了反而会出现「快照说 5 条、实际 8 条」的对不上。
     */
    public void snapshot(LocalDate date) {
        // 这里不校验管理员：定时任务没有登录上下文。
        // 管理端的入口在 StatsController 上单独拦（见 snapshot 接口）。
        if (date == null || !date.isBefore(LocalDate.now())) {
            throw BizException.of(1001, "只汇总今天以前的日期");
        }
        LocalDateTime from = date.atStartOfDay();
        LocalDateTime to = date.plusDays(1).atStartOfDay();
        Map<String, Object> c = statsMapper.windowCounters(from, to);

        StatDaily d = new StatDaily();
        d.setStatDate(date);
        d.setPostCount((int) lng(c, "posts"));
        d.setDoneCount((int) lng(c, "done"));
        d.setCommentCount((int) lng(c, "comments"));
        d.setNewUserCount((int) lng(c, "newUsers"));
        d.setActiveUserCount((int) lng(c, "activeUsers"));
        d.setMsgCount((int) lng(c, "messages"));
        d.setConvCount(0);
        d.setComputedAt(LocalDateTime.now());

        int updated = statsMapper.update(null, Wrappers.<StatDaily>lambdaUpdate()
                .eq(StatDaily::getStatDate, date)
                .set(StatDaily::getPostCount, d.getPostCount())
                .set(StatDaily::getDoneCount, d.getDoneCount())
                .set(StatDaily::getCommentCount, d.getCommentCount())
                .set(StatDaily::getNewUserCount, d.getNewUserCount())
                .set(StatDaily::getActiveUserCount, d.getActiveUserCount())
                .set(StatDaily::getMsgCount, d.getMsgCount())
                .set(StatDaily::getComputedAt, d.getComputedAt()));
        if (updated == 0) {
            try {
                statsMapper.insert(d);
            } catch (DuplicateKeyException e) {
                // 并发下两个请求都走了 insert，后一个转 update
                statsMapper.update(null, Wrappers.<StatDaily>lambdaUpdate()
                        .eq(StatDaily::getStatDate, date)
                        .set(StatDaily::getPostCount, d.getPostCount())
                        .set(StatDaily::getDoneCount, d.getDoneCount())
                        .set(StatDaily::getCommentCount, d.getCommentCount())
                        .set(StatDaily::getActiveUserCount, d.getActiveUserCount())
                        .set(StatDaily::getComputedAt, d.getComputedAt()));
            }
        }
        cache.clear();
    }

    // ---------------- 内部 ----------------

    @SuppressWarnings("unchecked")
    private <T> T cached(String key, Class<T> type, java.util.function.Supplier<T> supplier) {
        long now = System.currentTimeMillis();
        Cached<?> hit = cache.get(key);
        if (hit != null && hit.fresh(now)) {
            return (T) hit.value();
        }
        T value = supplier.get();
        String updatedAt = LocalDateTime.now().format(HH_MM);
        if (value instanceof AuthorStatsVo a) {
            a.setUpdatedAt(updatedAt);
        } else if (value instanceof AdminStatsVo ad) {
            ad.setUpdatedAt(updatedAt);
        }
        cache.put(key, new Cached<>(value, now, updatedAt));
        return value;
    }

    /** 缓存里的 updatedAt 不会因为命中而变 —— 它就是「这次数据是什么时候算的」 */
    private static long lng(Map<String, Object> m, String key) {
        if (m == null) {
            return 0;
        }
        Object v = m.get(key);
        if (v == null) {
            return 0;
        }
        if (v instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(v.toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static double dbl(Map<String, Object> m, String key) {
        if (m == null) {
            return 0;
        }
        Object v = m.get(key);
        if (v == null) {
            return 0;
        }
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(v.toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String str(Map<String, Object> m, String key) {
        if (m == null) {
            return null;
        }
        Object v = m.get(key);
        return v == null ? null : v.toString();
    }

    private static long nz(Long v) {
        return v == null ? 0 : v;
    }

    private static long nz(Integer v) {
        return v == null ? 0 : v;
    }

    private static double ratio(long part, long total) {
        return total == 0 ? 0 : round2((double) part / total);
    }

    /** 环比：昨日为 0 时返回 null，不显示「+∞%」 */
    private static Double delta(long today, long yesterday) {
        if (yesterday == 0) {
            return today == 0 ? 0.0 : null;
        }
        return round2((double) (today - yesterday) / yesterday);
    }

    private static double round2(double v) {
        return Math.round(v * 100) / 100.0;
    }

    private static String trim(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.valueOf(v);
    }

    /** 缓存命中时不该刷新时间，这里只给测试用 */
    public void clearCache() {
        cache.clear();
    }

    /** 便于单测：给定区间算环比 */
    static Double deltaForTest(long today, long yesterday) {
        return delta(today, yesterday);
    }

    /** 便于单测：TTL 判断 */
    boolean freshForTest(long at, long now) {
        return new Cached<>(null, at, "").fresh(now);
    }

    /** 便于单测：区间夹取 */
    static int clampRange(int days) {
        return Math.min(Math.max(days, 7), 30);
    }

    static Duration cacheTtl() {
        return Duration.ofMillis(CACHE_TTL_MS);
    }
}

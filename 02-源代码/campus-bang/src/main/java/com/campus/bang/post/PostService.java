package com.campus.bang.post;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campus.bang.common.BizException;
import com.campus.bang.common.PageResult;
import com.campus.bang.parse.ParseService;
import com.campus.bang.post.dto.PostBo;
import com.campus.bang.post.mapper.PostImageMapper;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PostService {

    private final PostMapper postMapper;
    private final UserMapper userMapper;
    private final ParseService parseService;
    private final com.campus.bang.guard.RateLimiter rateLimiter;
    private final PostImageMapper postImageMapper;
    private final com.campus.bang.org.OrgService orgService;
    private final com.campus.bang.guard.SensitiveWordFilter sensitiveWordFilter;
    private final com.campus.bang.media.MediaService mediaService;

    /** 配图最多三张；第一张同步成 coverImage，列表卡片只用一张图 */
    private static final int MAX_IMAGES = 3;

    /**
     * 同一用户 5 分钟内可发帖数。
     * 写死 3 帖会让「搬宿舍一次性出十本书」直接卡住，也让压测无法测出真实写性能。
     * 生产按社区规模调，压测环境放大。
     */
    @org.springframework.beans.factory.annotation.Value("${campus.guard.post-per-5min:3}")
    private int postPer5Min = 3;

    /** 批量补作者昵称，避免列表页 N+1 */
    private void fillNick(List<Post> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        List<Long> ids = list.stream().map(Post::getUserId).distinct().toList();
        Map<Long, String> nickMap = userMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(User::getId, User::getNickName));
        list.forEach(p -> p.setNickName(nickMap.getOrDefault(p.getUserId(), "同学")));
    }

    /**
     * 四态状态机：只有「进行中」能进终态，终态不可回退。
     * 作者只能办结(2)或撤回(3)；「已过期」(4) 由定时任务产生，不接受作者直接指定。
     */
    private static final Map<Short, Set<Short>> TRANSITIONS = Map.of(
            (short) 1, Set.of((short) 2, (short) 3)
    );

    /** 定时任务：把过了截止时间还在进行中的帖子置为已过期，返回处理条数 */
    public int expireOverdue() {
        LocalDateTime now = LocalDateTime.now();
        return postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                .eq(Post::getStatus, (short) 1)
                .lt(Post::getDeadline, now)
                .set(Post::getStatus, (short) 4)
                .set(Post::getClosedAt, now));
    }

    public PageResult<Post> page(String board, String keyword, Short status, long page, long size) {
        return page(board, keyword, status, null, null, false, "new", page, size);
    }

    public PageResult<Post> page(String board, String keyword, Short status, String category,
                                 boolean today, String sort, long page, long size) {
        return page(board, keyword, status, category, null, today, sort, page, size);
    }

    /**
     * 列表分页。today / sort / category / maxPrice 必须在服务端生效：
     * 前端只筛当前页会把第二页之后的数据漏掉。
     *
     * maxPrice 是 P3 查询解析的产物（「30 以内」），直接查 parsed_tags 的 jsonb，
     * 不用额外字段 —— 价格本来就是解析出来的，再存一列会两份数据不一致。
     */
    public PageResult<Post> page(String board, String keyword, Short status, String category,
                                 Double maxPrice, boolean today, String sort, long page, long size) {
        LambdaQueryWrapper<Post> qw = Wrappers.lambdaQuery();
        // 圈内帖不出圈：广场与搜索只看公共帖
        qw.isNull(Post::getOrgId);
        if (StringUtils.hasText(board)) {
            qw.eq(Post::getBoardCode, board);
        }
        if (StringUtils.hasText(category)) {
            qw.eq(Post::getCategory, category);
        }
        if (StringUtils.hasText(keyword)) {
            // % 和 _ 是 LIKE 通配符，用户搜「50%」不能变成匹配全部
            String like = escapeLike(keyword);
            qw.and(w -> w.like(Post::getTitle, like).or().like(Post::getContent, like));
        }
        if (maxPrice != null) {
            qw.apply("parsed_tags ->> 'price' IS NOT NULL AND (parsed_tags ->> 'price')::numeric <= {0}",
                    maxPrice);
        }
        if (status != null) {
            qw.eq(Post::getStatus, status);
        } else {
            // 首页默认不显示已办结：已经办完的事不该再占位置
            qw.ne(Post::getStatus, (short) 2);
        }
        if (today) {
            qw.ge(Post::getCreateTime, java.time.LocalDate.now().atStartOfDay());
        }
        if ("old".equalsIgnoreCase(sort)) {
            qw.orderByAsc(Post::getCreateTime);
        } else if ("deadline".equalsIgnoreCase(sort)) {
            // PostgreSQL 升序默认 NULLS LAST：没有截止时间的自然排最后
            qw.orderByAsc(Post::getDeadline).orderByDesc(Post::getCreateTime);
        } else {
            qw.orderByDesc(Post::getCreateTime);
        }

        Page<Post> result = postMapper.selectPage(new Page<>(page, size), qw);
        fillNick(result.getRecords());
        return PageResult.of(result.getRecords(), result.getTotal(), page, size);
    }

    /** 某个板块下实际用过的分类，给搜索页做筛选选项 */
    public List<String> categories(String board) {
        return postMapper.selectCategories(StringUtils.hasText(board) ? board : null);
    }

    /**
     * 关注流：只看我关注的人发的帖。
     * 一个都没关注时直接返回空页，不去查库 —— 这是最常见的情况，别让它变成一次全表扫描。
     */
    public PageResult<Post> pageByAuthors(List<Long> authorIds, String board, long page, long size) {
        if (authorIds == null || authorIds.isEmpty()) {
            return PageResult.of(List.of(), 0, page, size);
        }
        LambdaQueryWrapper<Post> qw = Wrappers.<Post>lambdaQuery()
                .in(Post::getUserId, authorIds)
                .isNull(Post::getOrgId)
                .ne(Post::getStatus, (short) 2);
        if (StringUtils.hasText(board)) {
            qw.eq(Post::getBoardCode, board);
        }
        qw.orderByDesc(Post::getCreateTime);

        Page<Post> result = postMapper.selectPage(new Page<>(page, size), qw);
        fillNick(result.getRecords());
        return PageResult.of(result.getRecords(), result.getTotal(), page, size);
    }

    /** 我的发布：全部状态都返回，按时间倒序 */
    public PageResult<Post> mine(Short status, long page, long size) {
        LambdaQueryWrapper<Post> qw = Wrappers.<Post>lambdaQuery()
                .eq(Post::getUserId, StpUtil.getLoginIdAsLong());
        if (status != null) {
            qw.eq(Post::getStatus, status);
        }
        qw.orderByDesc(Post::getCreateTime);

        Page<Post> result = postMapper.selectPage(new Page<>(page, size), qw);
        fillNick(result.getRecords());
        return PageResult.of(result.getRecords(), result.getTotal(), page, size);
    }

    public Post detail(Long id) {
        Post post = postMapper.selectById(id);
        if (post == null) {
            throw BizException.of(1004, "这条已经不在了");
        }
        // 圈内帖：必须是组织成员才看得到。作者本人例外（他可能已经退出组织）
        if (post.getOrgId() != null) {
            if (!cn.dev33.satoken.stp.StpUtil.isLogin()) {
                throw BizException.of(1002, "这是圈内帖，登录并加入组织后才能看");
            }
            long uid = StpUtil.getLoginIdAsLong();
            if (!post.getUserId().equals(uid)) {
                orgService.assertMember(post.getOrgId(), uid);
            }
        }
        // 浏览量自增，不整行更新
        postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                .eq(Post::getId, id)
                .setSql("view_count = view_count + 1"));
        post.setViewCount(post.getViewCount() == null ? 1 : post.getViewCount() + 1);
        fillNick(List.of(post));
        post.setParsedTags(postMapper.selectParsedTags(id));
        post.setImages(postImageMapper.selectUrls(id));
        return post;
    }

    /** 圈内帖列表：只有成员能看 */
    public PageResult<Post> pageByOrg(Long orgId, long page, long size) {
        orgService.assertMember(orgId, StpUtil.getLoginIdAsLong());
        Page<Post> result = postMapper.selectPage(new Page<>(page, size),
                Wrappers.<Post>lambdaQuery()
                        .eq(Post::getOrgId, orgId)
                        .ne(Post::getStatus, (short) 2)
                        .orderByDesc(Post::getCreateTime));
        fillNick(result.getRecords());
        return PageResult.of(result.getRecords(), result.getTotal(), page, size);
    }

    public Long create(PostBo bo) {
        // 5 分钟 3 帖。刷屏是校园板最常见的问题，先掐住发布频率
        rateLimiter.check("post:" + StpUtil.getLoginIdAsLong(), postPer5Min, 300);

        // 敏感词硬拦：默认关（观察期只提示），打开后命中直接 3001
        sensitiveWordFilter.assertClean(bo.getTitle(), bo.getContent());

        // 发到组织：必须是成员，否则圈内帖就成了绕过审核的通道
        if (bo.getOrgId() != null) {
            orgService.assertMember(bo.getOrgId(), StpUtil.getLoginIdAsLong());
        }

        Post post = new Post();
        post.setUserId(StpUtil.getLoginIdAsLong());
        post.setBoardCode(bo.getBoardCode());
        post.setCategory(bo.getCategory());
        post.setTitle(bo.getTitle());
        post.setContent(bo.getContent());
        post.setCoverImage(firstCover(bo));
        post.setOrgId(bo.getOrgId());
        post.setDeadline(bo.getDeadline());
        post.setCapacity(bo.getCapacity());
        post.setStatus((short) 1);
        post.setJoinedCount((short) 0);
        post.setViewCount(0);
        post.setCommentCount(0);
        post.setFavoriteCount(0);
        post.setContentVersion(0);
        post.setIsDeleted((short) 0);
        postMapper.insert(post);

        saveImages(post.getId(), bo.getImages());
        mediaService.bindToPost(post.getId(), post.getOrgId(), bo.getImages(), post.getUserId());

        // 规则解析：抽槽位写 parsed_tags，并记 b_parse_log。失败不影响发帖
        parseService.analyzePost(post);

        return post.getId();
    }

    /** 第一张图兼作封面：列表卡片只用一张，为它去 join 图库表不值得 */
    private static String firstCover(PostBo bo) {
        if (bo.getImages() != null && !bo.getImages().isEmpty() && bo.getImages().get(0) != null) {
            return bo.getImages().get(0);
        }
        return bo.getCoverImage();
    }

    /** 整体替换：先删后插。图片没有「单独编辑」这个动作 */
    private void saveImages(Long postId, List<String> images) {
        postImageMapper.deleteByPost(postId);
        if (images == null || images.isEmpty()) {
            return;
        }
        List<String> clean = images.stream()
                .filter(u -> u != null && !u.isBlank())
                .limit(MAX_IMAGES)
                .toList();
        for (int i = 0; i < clean.size(); i++) {
            PostImage img = new PostImage();
            img.setPostId(postId);
            img.setUrl(clean.get(i).trim());
            img.setSort((short) i);
            postImageMapper.insert(img);
        }
    }

    public void update(Long id, PostBo bo) {
        Post post = mustOwn(id);
        if (post.getStatus() != 1) {
            throw BizException.of(1005, "已结束的事不能再改");
        }
        // 改到某个组织也要是成员；改成公共帖（null）不需要
        if (bo.getOrgId() != null) {
            orgService.assertMember(bo.getOrgId(), StpUtil.getLoginIdAsLong());
        }

        // 用 UpdateWrapper 而不是 updateById：updateById 会跳过 null，
        // 导致「把截止时间/人数/封面清空」这种操作无效。
        int affected = postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                .eq(Post::getId, id)
                .eq(Post::getStatus, (short) 1)
                .set(Post::getBoardCode, bo.getBoardCode())
                .set(Post::getCategory, bo.getCategory())
                .set(Post::getTitle, bo.getTitle())
                .set(Post::getContent, bo.getContent())
                .set(Post::getCoverImage, firstCover(bo))
                .set(Post::getOrgId, bo.getOrgId())
                .set(Post::getDeadline, bo.getDeadline())
                .set(Post::getCapacity, bo.getCapacity())
                .setSql("content_version = content_version + 1")
                .set(Post::getUpdateTime, LocalDateTime.now())
                .set(Post::getUpdateBy, StpUtil.getLoginIdAsLong()));
        if (affected == 0) {
            throw BizException.of(1005, "已结束或状态已变化，不能再改");
        }

        saveImages(id, bo.getImages());
        // 可见性跟着帖子走：公开帖改成圈内帖时，图也要一起收紧
        mediaService.bindToPost(id, bo.getOrgId(), bo.getImages(), StpUtil.getLoginIdAsLong());

        post.setTitle(bo.getTitle());
        post.setContent(bo.getContent());
        // 取回递增后的版本号：解析结果按它写回，晚到的旧解析会被丢弃
        Post latest = postMapper.selectById(id);
        Integer version = latest == null ? null : latest.getContentVersion();
        post.setContentVersion(version == null ? 0 : version);
        parseService.analyzePost(post);
    }

    public void delete(Long id) {
        mustOwn(id);
        postImageMapper.deleteByPost(id);
        postMapper.deleteById(id);
    }

    /**
     * 改状态。target：2 已办结 / 3 已撤回 / 4 已过期。
     * 只有作者本人或管理员能改；只有「进行中」能进终态。
     */
    public void changeStatus(Long id, Short target) {
        Post post = mustOwn(id);
        Short current = post.getStatus();

        Set<Short> allowed = TRANSITIONS.getOrDefault(current, Set.of());
        if (!allowed.contains(target)) {
            throw BizException.of(1005, "状态不能这样改");
        }
        // 资讯板块没有「办结」这个动作，它本来就只是通知
        if (target == 2 && "news".equals(post.getBoardCode())) {
            throw BizException.of(1005, "通知类不需要标记已解决");
        }

        int affected = postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                .eq(Post::getId, id)
                .eq(Post::getStatus, current)
                .ne(target == 2, Post::getBoardCode, "news")
                .set(Post::getStatus, target)
                .set(Post::getClosedAt, LocalDateTime.now()));
        if (affected == 0) {
            throw BizException.of(1005, "状态已变化，请刷新后再试");
        }
    }

    /** LIKE 的通配符转义，避免用户输入 % _ 变成「匹配全部」 */
    private static String escapeLike(String keyword) {
        return keyword.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }

    /**
     * P4 相似帖匹配：同板块、近 30 天、还在进行中，按「同分类 + 标题共现词」打分。
     *
     * 为什么不用向量：规则只能做关键词交集，「钱包」匹配不到「皮夹」——这是规则的天花板，
     * 写在《产品蓝图》D6 里。但在这个场景够用：丢卡找卡、出教材找教材，词是高度重合的。
     */
    public List<Post> similar(Long id, int limit) {
        Post base = postMapper.selectById(id);
        if (base == null) {
            throw BizException.of(1004, "这条已经不在了");
        }
        int size = Math.min(Math.max(limit, 1), 10);
        List<Post> candidates = postMapper.selectList(Wrappers.<Post>lambdaQuery()
                .eq(Post::getBoardCode, base.getBoardCode())
                .eq(Post::getStatus, (short) 1)
                .ne(Post::getId, id)
                .ge(Post::getCreateTime, LocalDateTime.now().minusDays(30))
                .orderByDesc(Post::getCreateTime)
                .last("limit 100"));
        if (candidates.isEmpty()) {
            return List.of();
        }

        Set<String> baseTokens = tokens(base.getTitle());
        Map<Long, Integer> scores = new java.util.HashMap<>();
        for (Post p : candidates) {
            int score = 0;
            if (base.getCategory() != null && base.getCategory().equals(p.getCategory())) {
                score += 3;
            }
            for (String t : tokens(p.getTitle())) {
                if (baseTokens.contains(t)) {
                    score++;
                }
            }
            if (score > 0) {
                scores.put(p.getId(), score);
            }
        }
        List<Post> out = candidates.stream()
                .filter(p -> scores.containsKey(p.getId()))
                .sorted((a, b) -> Integer.compare(scores.get(b.getId()), scores.get(a.getId())))
                .limit(size)
                .toList();
        List<Post> result = new java.util.ArrayList<>(out);
        fillNick(result);
        return result;
    }

    /** 标题切成二字词：中文按相邻两字，英文数字按整词 */
    static Set<String> tokens(String title) {
        Set<String> out = new java.util.HashSet<>();
        if (title == null) {
            return out;
        }
        String text = title.replaceAll("[\\s\\p{Punct}]+", " ").trim();
        for (String chunk : text.split(" ")) {
            if (chunk.isEmpty()) {
                continue;
            }
            if (chunk.matches("[A-Za-z0-9]+")) {
                out.add(chunk.toLowerCase());
                continue;
            }
            for (int i = 0; i + 1 < chunk.length(); i++) {
                out.add(chunk.substring(i, i + 2));
            }
        }
        return out;
    }

    private Post mustOwn(Long id) {
        Post post = postMapper.selectById(id);
        if (post == null) {
            throw BizException.of(1004, "这条已经不在了");
        }
        long uid = StpUtil.getLoginIdAsLong();
        Object role = StpUtil.getSession().get("role");
        boolean admin = role instanceof Number n && n.intValue() == 1;
        if (!post.getUserId().equals(uid) && !admin) {
            throw BizException.of(1003, "这不是你发的");
        }
        return post;
    }
}

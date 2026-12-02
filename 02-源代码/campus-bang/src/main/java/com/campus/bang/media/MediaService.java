package com.campus.bang.media;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.bang.common.BizException;
import com.campus.bang.media.mapper.MediaMapper;
import com.campus.bang.org.OrgService;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/**
 * 上传文件的登记与读取判定。
 *
 * 三条规则：
 * 1. 文件一落盘就登记，默认只有上传者能看（发布前预览需要）；
 * 2. 帖子发布时把图绑定到帖子，可见性跟着帖子走（公开 / 圈内）；
 * 3. 读取时逐次判定，不依赖「URL 猜不到」。
 *
 * 判定失败一律当作「不存在」，不返回 403 —— 403 会告诉对方「这个文件确实存在」。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MediaService {

    private final MediaMapper mediaMapper;
    private final UserMapper userMapper;
    private final OrgService orgService;

    /** 组织成员判定缓存：TTL 60s，键为 orgId*1e6+uid */
    private final com.campus.bang.common.TtlCache<Long, Boolean> memberCache =
            new com.campus.bang.common.TtlCache<>(60_000, 20_000);

    /** 读取方身份。token 无效或账号停用一律视为游客 */
    public record Viewer(Long id, boolean admin) {
        public static final Viewer ANONYMOUS = new Viewer(null, false);
    }

    public void register(String path, Long ownerId) {
        Media media = new Media();
        media.setPath(path);
        media.setOwnerId(ownerId);
        media.setVisibility(Media.OWNER_ONLY);
        media.setIsDeleted((short) 0);
        mediaMapper.insert(media);
    }

    public Media findByPath(String path) {
        return mediaMapper.selectOne(Wrappers.<Media>lambdaQuery()
                .eq(Media::getPath, path).last("limit 1"));
    }

    /**
     * 把帖子引用的图绑定到帖子。
     * 传进来的 URL 必须是本人上传、或本来就是公开的图；
     * 否则说明有人把别人的圈内图地址抄进了自己的帖子，直接拒绝。
     */
    @Transactional
    public void bindToPost(Long postId, Long orgId, List<String> urls, Long ownerId) {
        short visibility = orgId == null ? Media.PUBLIC : Media.ORG_ONLY;

        // 已在帖子里的图：跟随帖子可见性变化（公开帖改成圈内帖时，图也要跟着收紧）
        mediaMapper.update(null, Wrappers.<Media>lambdaUpdate()
                .eq(Media::getPostId, postId)
                .set(Media::getVisibility, visibility)
                .set(Media::getOrgId, orgId));

        if (urls == null || urls.isEmpty()) {
            return;
        }
        for (String url : urls) {
            if (url == null || url.isBlank()) {
                continue;
            }
            Media media = findByPath(url.trim());
            if (media == null) {
                throw BizException.of(1001, "配图不存在，请重新上传");
            }
            boolean mine = Objects.equals(media.getOwnerId(), ownerId);
            boolean alreadyPublic = media.getVisibility() != null && media.getVisibility() == Media.PUBLIC;
            if (!mine && !alreadyPublic) {
                throw BizException.of(1001, "配图不可用，请重新上传");
            }
            if (mine && media.getPostId() == null) {
                mediaMapper.update(null, Wrappers.<Media>lambdaUpdate()
                        .eq(Media::getId, media.getId())
                        .set(Media::getPostId, postId)
                        .set(Media::getOrgId, orgId)
                        .set(Media::getVisibility, visibility));
            }
        }
    }

    /** 头像：本人上传、且未绑定到帖子，转为公开 */
    @Transactional
    public void bindAvatar(String path, Long ownerId) {
        makePublic(path, ownerId, false);
    }

    /** 公开化：头像与广告素材走这里；admin=true 时不限制上传者（换人编辑也能生效） */
    @Transactional
    public void makePublic(String path, Long ownerId, boolean admin) {
        if (path == null || path.isBlank()) {
            return;
        }
        var update = Wrappers.<Media>lambdaUpdate()
                .eq(Media::getPath, path.trim())
                .set(Media::getVisibility, Media.PUBLIC);
        if (!admin) {
            update.eq(Media::getOwnerId, ownerId);
        }
        mediaMapper.update(null, update);
    }

    public Viewer resolve(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Viewer.ANONYMOUS;
        }
        Object loginId = StpUtil.getLoginIdByToken(rawToken);
        if (loginId == null) {
            return Viewer.ANONYMOUS;
        }
        long uid = Long.parseLong(loginId.toString());
        User user = userMapper.selectById(uid);
        if (user == null || user.getStatus() == null || user.getStatus() != 1) {
            return Viewer.ANONYMOUS;
        }
        return new Viewer(uid, user.getRole() != null && user.getRole() == 1);
    }

    public boolean canRead(Media media, Viewer viewer) {
        short visibility = media.getVisibility() == null ? Media.OWNER_ONLY : media.getVisibility();
        if (visibility == Media.PUBLIC) {
            return true;
        }
        if (viewer == null || viewer.id() == null) {
            return false;
        }
        if (viewer.admin()) {
            return true;
        }
        if (visibility == Media.OWNER_ONLY) {
            return Objects.equals(media.getOwnerId(), viewer.id());
        }
        if (visibility == Media.ORG_ONLY) {
            if (media.getOrgId() == null) {
                return false;
            }
            long orgId = media.getOrgId();
            long uid = viewer.id();
            // 成员关系 60 秒内可短暂不一致：图片列表会一次请求多张，逐张查库太浪费
            Boolean member = memberCache.get(orgId * 1_000_000L + uid,
                    () -> orgService.isMember(orgId, uid));
            return Boolean.TRUE.equals(member);
        }
        return false;
    }
}

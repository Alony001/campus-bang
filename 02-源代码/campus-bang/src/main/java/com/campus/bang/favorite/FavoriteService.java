package com.campus.bang.favorite;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campus.bang.common.Authz;
import com.campus.bang.common.BizException;
import com.campus.bang.common.PageResult;
import com.campus.bang.favorite.mapper.FavoriteMapper;
import com.campus.bang.post.Post;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.user.User;
import com.campus.bang.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 收藏。
 *
 * favorite_count 是冗余计数，改它必须和 b_favorite 的增删在同一个事务里，
 * 否则并发下会漂。这里用「谁成功删了行谁才减」的写法，重复点击不会多减。
 */
@Service
@RequiredArgsConstructor
public class FavoriteService {

    private final FavoriteMapper favoriteMapper;
    private final PostMapper postMapper;
    private final UserMapper userMapper;

    @Transactional
    public Map<String, Object> toggle(Long postId) {
        Post post = postMapper.selectById(postId);
        if (post == null) {
            throw BizException.of(1004, "这条已经不在了");
        }
        long uid = Authz.uid();

        Favorite exists = favoriteMapper.selectOne(Wrappers.<Favorite>lambdaQuery()
                .eq(Favorite::getUserId, uid)
                .eq(Favorite::getPostId, postId));

        boolean favorited;
        if (exists != null) {
            int deleted = favoriteMapper.deleteById(exists.getId());
            if (deleted > 0) {
                postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                        .eq(Post::getId, postId)
                        .setSql("favorite_count = greatest(favorite_count - 1, 0)"));
            }
            favorited = false;
        } else {
            Favorite f = new Favorite();
            f.setUserId(uid);
            f.setPostId(postId);
            try {
                favoriteMapper.insert(f);
                postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                        .eq(Post::getId, postId)
                        .setSql("favorite_count = favorite_count + 1"));
            } catch (DuplicateKeyException e) {
                // 并发双击：唯一键兜底，已收藏就是已收藏，不重复加计数
            }
            favorited = true;
        }

        Post latest = postMapper.selectById(postId);
        Map<String, Object> out = new HashMap<>();
        out.put("favorited", favorited);
        out.put("count", latest == null || latest.getFavoriteCount() == null ? 0 : latest.getFavoriteCount());
        return out;
    }

    public boolean isFavorited(Long postId) {
        Long n = favoriteMapper.selectCount(Wrappers.<Favorite>lambdaQuery()
                .eq(Favorite::getUserId, Authz.uid())
                .eq(Favorite::getPostId, postId));
        return n != null && n > 0;
    }

    /**
     * 我的收藏。先按收藏时间取一页 id，再按 id 取帖子并保持收藏顺序 ——
     * 直接 join 分页会把「收藏顺序」和「发帖顺序」搞混。
     */
    public PageResult<Post> page(long page, long size) {
        long uid = Authz.uid();
        Page<Favorite> result = favoriteMapper.selectPage(new Page<>(page, size),
                Wrappers.<Favorite>lambdaQuery()
                        .eq(Favorite::getUserId, uid)
                        .orderByDesc(Favorite::getCreateTime));

        List<Long> ids = result.getRecords().stream().map(Favorite::getPostId).toList();
        if (ids.isEmpty()) {
            return PageResult.of(List.of(), result.getTotal(), page, size);
        }

        Map<Long, Post> byId = postMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(Post::getId, p -> p));
        List<Post> ordered = ids.stream().map(byId::get).filter(p -> p != null).toList();

        // 批量补昵称，避免 N+1
        List<Long> uids = ordered.stream().map(Post::getUserId).distinct().toList();
        if (!uids.isEmpty()) {
            Map<Long, String> nicks = userMapper.selectBatchIds(uids).stream()
                    .collect(Collectors.toMap(User::getId, User::getNickName));
            ordered.forEach(p -> p.setNickName(nicks.getOrDefault(p.getUserId(), "同学")));
        }
        return PageResult.of(ordered, result.getTotal(), page, size);
    }
}

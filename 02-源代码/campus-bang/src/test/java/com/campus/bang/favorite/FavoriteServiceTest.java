package com.campus.bang.favorite;

import cn.dev33.satoken.stp.StpUtil;
import com.campus.bang.TableMeta;
import com.campus.bang.common.BizException;
import com.campus.bang.favorite.mapper.FavoriteMapper;
import com.campus.bang.post.Post;
import com.campus.bang.post.mapper.PostMapper;
import com.campus.bang.user.mapper.UserMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.dao.DuplicateKeyException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 收藏的计数是冗余字段，改它必须和 b_favorite 的增删在同一个事务里，
 * 而且「谁成功删了行谁才减」—— 否则连点两下取消收藏会把计数减成负数。
 */
class FavoriteServiceTest {

    private final FavoriteMapper favoriteMapper = mock(FavoriteMapper.class);
    private final PostMapper postMapper = mock(PostMapper.class);
    private final FavoriteService service =
            new FavoriteService(favoriteMapper, postMapper, mock(UserMapper.class));
    private MockedStatic<StpUtil> auth;

    @BeforeAll
    static void initMeta() {
        TableMeta.init(Favorite.class, Post.class);
    }

    @BeforeEach
    void login() {
        auth = mockStatic(StpUtil.class);
        auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
    }

    @AfterEach
    void close() {
        auth.close();
    }

    private static Post post(long id, int favCount) {
        Post p = new Post();
        p.setId(id);
        p.setUserId(9L);
        p.setFavoriteCount(favCount);
        return p;
    }

    @Test
    void favoriteThenReturnFreshCount() {
        when(postMapper.selectById(1L)).thenReturn(post(1L, 3), post(1L, 4));
        when(favoriteMapper.selectOne(any())).thenReturn(null);
        when(favoriteMapper.insert(any(Favorite.class))).thenReturn(1);

        Map<String, Object> r = service.toggle(1L);
        assertEquals(true, r.get("favorited"));
        assertEquals(4, r.get("count"));
        verify(postMapper).update(isNull(), any());
    }

    @Test
    void unfavoriteDecrementsOnlyWhenRowActuallyDeleted() {
        Favorite f = new Favorite();
        f.setId(11L);
        when(postMapper.selectById(1L)).thenReturn(post(1L, 3), post(1L, 2));
        when(favoriteMapper.selectOne(any())).thenReturn(f);
        when(favoriteMapper.deleteById(11L)).thenReturn(1);

        Map<String, Object> r = service.toggle(1L);
        assertEquals(false, r.get("favorited"));
        assertEquals(2, r.get("count"));
        verify(postMapper).update(isNull(), any());
    }

    @Test
    void concurrentDoubleClickDoesNotDoubleCount() {
        // 唯一键兜底：第二次 insert 抛 DuplicateKey，计数不能再加一次
        when(postMapper.selectById(1L)).thenReturn(post(1L, 3), post(1L, 4));
        when(favoriteMapper.selectOne(any())).thenReturn(null);
        when(favoriteMapper.insert(any(Favorite.class))).thenThrow(new DuplicateKeyException("uk_fav_user_post"));

        Map<String, Object> r = service.toggle(1L);
        assertEquals(true, r.get("favorited"));
        verify(postMapper, never()).update(isNull(), any());
    }

    @Test
    void missingPostIsReportedAsGone() {
        when(postMapper.selectById(404L)).thenReturn(null);
        assertEquals(1004, assertThrows(BizException.class, () -> service.toggle(404L)).getCode());
    }

    @Test
    void isFavoritedReadsCountNotList() {
        when(favoriteMapper.selectCount(any())).thenReturn(1L);
        assertTrue(service.isFavorited(1L));
        when(favoriteMapper.selectCount(any())).thenReturn(0L);
        assertFalse(service.isFavorited(1L));
    }
}

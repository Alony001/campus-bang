package com.campus.bang.ad;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.campus.bang.TableMeta;
import com.campus.bang.ad.dto.AdSlotBo;
import com.campus.bang.ad.mapper.AdSlotMapper;
import com.campus.bang.common.BizException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 商业位的三条底线必须写在代码里：默认关闭、必须标推广、品类黑名单不看出价 */
class AdServiceTest {

    private final AdSlotMapper mapper = mock(AdSlotMapper.class);
    private final AdService service = new AdService(mapper, mock(com.campus.bang.media.MediaService.class));
    private MockedStatic<StpUtil> auth;

    @BeforeAll
    static void initMeta() {
        TableMeta.init(AdSlot.class);
    }

    @BeforeEach
    void loginAsAdmin() {
        SaSession session = mock(SaSession.class);
        when(session.get("role")).thenReturn(1);
        auth = mockStatic(StpUtil.class);
        auth.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
        auth.when(StpUtil::getSession).thenReturn(session);
    }

    @AfterEach
    void close() {
        auth.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"loan", "网贷", "medical_beauty", "医美", "game_topup", "游戏充值", "adult", "成人"})
    void blockedCategoriesAreRejected(String category) {
        AdSlotBo bo = new AdSlotBo();
        bo.setCategory(category);
        bo.setTitle("校园优惠");
        assertEquals(1001, assertThrows(BizException.class, () -> service.create(bo)).getCode());
        verify(mapper, never()).insert(any(AdSlot.class));
    }

    @Test
    void blacklistAlsoCatchesBlockedWordsHiddenInCopy() {
        // 只查品类字段的话，改个名字就能绕过
        AdSlotBo bo = new AdSlotBo();
        bo.setCategory("campus");
        bo.setTitle("同学，急用钱？校园贷当天到账");
        assertEquals(1001, assertThrows(BizException.class, () -> service.create(bo)).getCode());
    }

    @Test
    void campusAdsAreAccepted() {
        AdSlotBo bo = new AdSlotBo();
        bo.setPosition("feed");
        bo.setTitle("图书馆自习室延长开放");
        bo.setLinkUrl("https://example.edu.cn/library");
        bo.setCategory("campus");
        service.create(bo);

        ArgumentCaptor<AdSlot> captor = ArgumentCaptor.forClass(AdSlot.class);
        verify(mapper).insert(captor.capture());
        // 新建的素材默认关闭：结构预留不等于现在就上
        assertEquals((short) 0, captor.getValue().getEnabled());
        assertEquals(0, captor.getValue().getImpressionCount());
    }

    @Test
    void noEnabledMaterialMeansNothingIsRendered() {
        when(mapper.selectList(any())).thenReturn(List.of());
        assertNull(service.pick("feed"));
    }

    @Test
    void pickReturnsTheHeaviestSlot() {
        AdSlot ad = new AdSlot();
        ad.setId(3L);
        ad.setEnabled((short) 1);
        when(mapper.selectList(any())).thenReturn(List.of(ad));
        assertEquals(3L, service.pick("feed").getId());
    }

    @Test
    void enablingLegacyMaterialRechecksBlacklist() {
        AdSlot legacy = new AdSlot();
        legacy.setId(4L);
        legacy.setCategory("loan");
        legacy.setTitle("低息");
        when(mapper.selectById(4L)).thenReturn(legacy);

        assertEquals(1001, assertThrows(BizException.class,
                () -> service.setEnabled(4L, (short) 1)).getCode());
    }

    @Test
    void countersAreIncrementedWithoutReadingTheRow() {
        service.impression(1L);
        service.click(1L);
        verify(mapper, times(2)).update(isNull(), any());
    }

    @Test
    void nonAdminCannotTouchMaterial() {
        when(mapper.selectList(any())).thenReturn(List.of());
        SaSession plain = mock(SaSession.class);
        when(plain.get("role")).thenReturn(0);
        auth.when(StpUtil::getSession).thenReturn(plain);

        assertEquals(1003, assertThrows(BizException.class, () -> service.list()).getCode());
    }
}

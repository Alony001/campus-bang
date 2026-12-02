package com.campus.bang.ad;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.bang.ad.dto.AdSlotBo;
import com.campus.bang.ad.mapper.AdSlotMapper;
import com.campus.bang.common.Authz;
import com.campus.bang.common.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 商业位。
 *
 * 三条底线写进代码，不只是写在文档里：
 * 1. 默认关闭 —— enabled 默认 0，没有启用行时接口返回 null，前端什么都不渲染；
 * 2. 必须标「推广」—— 前端渲染时固定带「推广」角标，不允许伪装成帖子；
 * 3. 品类黑名单 —— 网贷、医美、游戏充值、成人内容，命中直接拒绝保存，不看出价。
 */
@Service
@RequiredArgsConstructor
public class AdService {

    /** 品类黑名单。英文代码与中文名都拦，避免前端传哪种都漏 */
    private static final Set<String> BLOCKED = Set.of(
            "loan", "网贷", "校园贷", "现金贷",
            "medical_beauty", "医美", "整形",
            "game_topup", "游戏充值", "氪金",
            "adult", "成人", "色情");

    private final AdSlotMapper adSlotMapper;
    private final com.campus.bang.media.MediaService mediaService;

    /**
     * 取一条可投放的素材。没有就返回 null —— 前端据此完全不渲染，
     * 而不是渲染一个空盒子占位。
     */
    public AdSlot pick(String position) {
        LocalDateTime now = LocalDateTime.now();
        List<AdSlot> list = adSlotMapper.selectList(Wrappers.<AdSlot>lambdaQuery()
                .eq(AdSlot::getPosition, position)
                .eq(AdSlot::getEnabled, (short) 1)
                .and(w -> w.isNull(AdSlot::getStartAt).or().le(AdSlot::getStartAt, now))
                .and(w -> w.isNull(AdSlot::getEndAt).or().ge(AdSlot::getEndAt, now))
                .orderByDesc(AdSlot::getWeight)
                .orderByDesc(AdSlot::getId)
                .last("limit 1"));
        return list.isEmpty() ? null : list.get(0);
    }

    /** 展示计数，CPM 用。找不到素材不算错，静默返回 */
    public void impression(Long id) {
        adSlotMapper.update(null, Wrappers.<AdSlot>lambdaUpdate()
                .eq(AdSlot::getId, id)
                .setSql("impression_count = impression_count + 1"));
    }

    /** 点击计数，CPC 用 */
    public void click(Long id) {
        adSlotMapper.update(null, Wrappers.<AdSlot>lambdaUpdate()
                .eq(AdSlot::getId, id)
                .setSql("click_count = click_count + 1"));
    }

    // ---------------- 管理端 ----------------

    public List<AdSlot> list() {
        Authz.requireAdmin();
        return adSlotMapper.selectList(Wrappers.<AdSlot>lambdaQuery()
                .orderByAsc(AdSlot::getPosition)
                .orderByDesc(AdSlot::getWeight));
    }

    public Long create(AdSlotBo bo) {
        Authz.requireAdmin();
        checkCategory(bo);
        AdSlot ad = new AdSlot();
        ad.setEnabled((short) 0);
        apply(ad, bo);
        ad.setImpressionCount(0);
        ad.setClickCount(0);
        ad.setIsDeleted((short) 0);
        adSlotMapper.insert(ad);
        // 素材要给学生看：上传时是「仅上传者」，投放时转公开
        mediaService.makePublic(bo.getImageUrl(), Authz.uid(), true);
        return ad.getId();
    }

    public void update(Long id, AdSlotBo bo) {
        Authz.requireAdmin();
        checkCategory(bo);
        AdSlot exists = adSlotMapper.selectById(id);
        if (exists == null) {
            throw BizException.of(1004, "这条素材不在了");
        }
        adSlotMapper.update(null, Wrappers.<AdSlot>lambdaUpdate()
                .eq(AdSlot::getId, id)
                .set(AdSlot::getPosition, bo.getPosition())
                .set(AdSlot::getTitle, bo.getTitle())
                .set(AdSlot::getSubtitle, bo.getSubtitle())
                .set(AdSlot::getImageUrl, bo.getImageUrl())
                .set(AdSlot::getLinkUrl, bo.getLinkUrl())
                .set(AdSlot::getAdvertiser, bo.getAdvertiser())
                .set(AdSlot::getCategory, bo.getCategory())
                .set(AdSlot::getEnabled, bo.getEnabled() == null ? (short) 0 : bo.getEnabled())
                .set(AdSlot::getWeight, bo.getWeight() == null ? (short) 0 : bo.getWeight())
                .set(AdSlot::getStartAt, bo.getStartAt())
                .set(AdSlot::getEndAt, bo.getEndAt())
                .set(AdSlot::getUpdateBy, Authz.uid()));
        mediaService.makePublic(bo.getImageUrl(), Authz.uid(), true);
    }

    /** 总开关。默认关闭，开启必须显式调用 */
    public void setEnabled(Long id, Short enabled) {
        Authz.requireAdmin();
        short v = enabled == null ? 0 : enabled;
        if (v != 0 && v != 1) {
            throw BizException.of(1001, "开关只能是 0 或 1");
        }
        AdSlot exists = adSlotMapper.selectById(id);
        if (exists == null) {
            throw BizException.of(1004, "这条素材不在了");
        }
        if (v == 1) {
            // 开启前再拦一次：素材可能是老数据，或品类字段后来才补的
            checkCategoryText(exists.getCategory(), exists.getTitle(), exists.getSubtitle());
        }
        adSlotMapper.update(null, Wrappers.<AdSlot>lambdaUpdate()
                .eq(AdSlot::getId, id)
                .set(AdSlot::getEnabled, v)
                .set(AdSlot::getUpdateBy, Authz.uid()));
    }

    public void delete(Long id) {
        Authz.requireAdmin();
        adSlotMapper.deleteById(id);
    }

    /** 当前启用数量，看板与文档都用它证明「默认关闭」 */
    public long enabledCount() {
        Long n = adSlotMapper.selectCount(Wrappers.<AdSlot>lambdaQuery()
                .eq(AdSlot::getEnabled, (short) 1));
        return n == null ? 0 : n;
    }

    // ---------------- 内部 ----------------

    static void checkCategory(AdSlotBo bo) {
        checkCategoryText(bo.getCategory(), bo.getTitle(), bo.getSubtitle());
    }

    /** 品类与文案一起查：只查品类，改个名字就能绕过 */
    static void checkCategoryText(String category, String title, String subtitle) {
        StringBuilder all = new StringBuilder();
        if (category != null) {
            all.append(category.toLowerCase(Locale.ROOT)).append(' ');
        }
        if (title != null) {
            all.append(title).append(' ');
        }
        if (subtitle != null) {
            all.append(subtitle);
        }
        String text = all.toString().toLowerCase(Locale.ROOT);
        for (String bad : BLOCKED) {
            if (text.contains(bad.toLowerCase(Locale.ROOT))) {
                throw BizException.of(1001,
                        "不接与校园无关的品类（网贷、医美、游戏充值、成人内容），这条不能上");
            }
        }
    }

    private void apply(AdSlot ad, AdSlotBo bo) {
        ad.setPosition(bo.getPosition());
        ad.setTitle(bo.getTitle().trim());
        ad.setSubtitle(bo.getSubtitle());
        ad.setImageUrl(bo.getImageUrl());
        ad.setLinkUrl(bo.getLinkUrl().trim());
        ad.setAdvertiser(bo.getAdvertiser());
        ad.setCategory(bo.getCategory());
        ad.setEnabled(bo.getEnabled() == null ? (short) 0 : bo.getEnabled());
        ad.setWeight(bo.getWeight() == null ? (short) 0 : bo.getWeight());
        ad.setStartAt(bo.getStartAt());
        ad.setEndAt(bo.getEndAt());
    }
}

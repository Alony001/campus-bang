package com.campus.bang.ad;

import cn.dev33.satoken.annotation.SaIgnore;
import com.campus.bang.ad.dto.AdSlotBo;
import com.campus.bang.common.R;
import com.campus.bang.log.Log;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 广告位。
 * 取素材与计数对游客开放（@SaIgnore）—— 广告本来就要给未登录的人看；
 * 管理端接口在 /api/ads/admin/** 下，由 Service 里的 requireAdmin 拦。
 */
@RestController
@RequestMapping("/api/ads")
@RequiredArgsConstructor
public class AdController {

    private final AdService adService;

    /** 没有可投放素材时 data 为 null，前端据此完全不渲染 */
    @SaIgnore
    @GetMapping
    public R<AdSlot> pick(@RequestParam(defaultValue = "feed") String position) {
        return R.ok(adService.pick(position));
    }

    @SaIgnore
    @PostMapping("/{id}/impression")
    public R<Void> impression(@PathVariable Long id) {
        adService.impression(id);
        return R.ok();
    }

    @SaIgnore
    @PostMapping("/{id}/click")
    public R<Void> click(@PathVariable Long id) {
        adService.click(id);
        return R.ok();
    }

    @GetMapping("/admin")
    public R<List<AdSlot>> list() {
        return R.ok(adService.list());
    }

    @Log(title = "广告素材", businessType = 1)
    @PostMapping("/admin")
    public R<Long> create(@Valid @RequestBody AdSlotBo bo) {
        return R.ok(adService.create(bo));
    }

    @Log(title = "广告素材", businessType = 2)
    @PutMapping("/admin/{id}")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody AdSlotBo bo) {
        adService.update(id, bo);
        return R.ok();
    }

    /** 总开关，默认关闭 */
    @Log(title = "广告开关", businessType = 2)
    @PutMapping("/admin/{id}/enabled")
    public R<Void> setEnabled(@PathVariable Long id, @RequestParam Short enabled) {
        adService.setEnabled(id, enabled);
        return R.ok();
    }

    @Log(title = "广告素材", businessType = 3)
    @DeleteMapping("/admin/{id}")
    public R<Void> delete(@PathVariable Long id) {
        adService.delete(id);
        return R.ok();
    }

    /** 当前启用数量，用于证明「默认关闭」 */
    @GetMapping("/admin/enabled-count")
    public R<Long> enabledCount() {
        return R.ok(adService.enabledCount());
    }
}

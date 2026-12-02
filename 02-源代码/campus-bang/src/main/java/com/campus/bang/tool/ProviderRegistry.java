package com.campus.bang.tool;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * 适配器注册表。真实适配器只要声明成 {@code @Component} 并实现 {@link TimetableProvider}，
 * 就会被自动收进来 —— 加一个学校不用改任何现有代码。
 *
 * 没有适配器时整个同步入口自动消失，不需要再改开关。
 */
@Component
@RequiredArgsConstructor
public class ProviderRegistry {

    private final List<TimetableProvider> providers;

    public Optional<TimetableProvider> find(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        return providers.stream()
                .filter(p -> code.equalsIgnoreCase(p.code()))
                .filter(TimetableProvider::available)
                .findFirst();
    }

    /** 当前可用的适配器标识，给管理端展示「能选哪些」 */
    public List<String> availableCodes() {
        return providers.stream().filter(TimetableProvider::available)
                .map(TimetableProvider::code).toList();
    }

    public boolean hasAnyAvailable() {
        return providers.stream().anyMatch(TimetableProvider::available);
    }

    public String describe(String code) {
        return providers.stream()
                .filter(p -> p.code().equalsIgnoreCase(code))
                .map(TimetableProvider::displayName)
                .findFirst()
                .orElse("未注册");
    }
}

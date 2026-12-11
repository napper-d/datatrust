package com.example.datatrust.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 契约包（{@code packs/}）位置。
 *
 * <p>{@code datatrust.packs.root} 是首选路径；找不到时 {@link PackLocator} 会按常见布局回退，
 * 因此从仓库根目录或从 {@code backend/} 启动都能工作。
 */
@ConfigurationProperties(prefix = "datatrust.packs")
public record PackProperties(String root) {

    public PackProperties {
        if (root == null || root.isBlank()) {
            root = "../packs";
        }
    }
}

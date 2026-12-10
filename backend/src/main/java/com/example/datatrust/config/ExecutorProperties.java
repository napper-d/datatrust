package com.example.datatrust.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 执行层默认配置。
 */
@ConfigurationProperties(prefix = "datatrust.executor")
public record ExecutorProperties(
        int defaultTimeoutMs,
        int maxRows
) {

    public ExecutorProperties {
        if (defaultTimeoutMs <= 0) {
            defaultTimeoutMs = 60_000;
        }
        if (maxRows <= 0) {
            maxRows = 10_000;
        }
    }
}

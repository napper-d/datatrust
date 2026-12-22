package com.example.datatrust.web.dto;

import java.util.List;

/**
 * 一个契约包的一键装载计划（只读）。
 *
 * @param available      是否存在可解析的 {@code bootstrap.yaml}
 * @param message        不可用时的原因
 * @param latestJob      该 pack 最近一次装载任务（没有则为 null）
 */
public record BootstrapPlanView(
        String packId,
        boolean available,
        String description,
        List<Step> steps,
        String defaultDataDir,
        String defaultEtlRepo,
        BootstrapJobView latestJob,
        String message
) {

    /**
     * @param loader {@code pg} / {@code hive} / {@code neo4j} / {@code script}
     */
    public record Step(String id, String loader, String description) {
    }
}

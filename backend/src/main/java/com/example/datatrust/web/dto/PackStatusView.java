package com.example.datatrust.web.dto;

import java.util.List;

/**
 * 一个契约包（{@code packs/{id}/}）的就绪状态。
 *
 * <p>给界面用：告诉用户文件该放哪、哪些还缺、能不能导入。检查项是通用列表，
 * 前端不需要为每种检查写分支。
 */
public record PackStatusView(
        String id,
        String path,
        String version,
        int cases,
        int implementations,
        boolean imported,
        Long suiteId,
        List<Check> checks,
        List<String> missing,
        int missingTotal
) {

    /**
     * @param status {@code OK} / {@code PARTIAL} / {@code MISSING} / {@code ERROR}
     */
    public record Check(String label, String status, String detail) {
    }
}

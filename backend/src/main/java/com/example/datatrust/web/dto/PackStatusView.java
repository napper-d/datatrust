package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 一个契约包（{@code packs/{id}/}）的就绪状态。
 *
 * <p>给界面用：告诉用户文件该放哪、哪些还缺、能不能导入。检查项是通用列表，
 * 前端不需要为每种检查写分支。
 */
@Schema(description = "一个契约包的就绪状态与逐项检查结果（只读检查，不写库也不改磁盘）")
public record PackStatusView(
        @Schema(description = "契约包目录名（packs/ 下的目录名）", example = "movie-dw")
        String id,
        @Schema(description = "相对仓库根目录的路径", example = "packs/movie-dw")
        String path,
        @Schema(description = "suite.yaml 中声明的契约版本；suite.yaml 不可解析时省略", example = "20261202")
        String version,
        @Schema(description = "用例数", example = "17")
        int cases,
        @Schema(description = "实现项数（用例声明的引擎实现总数）", example = "33")
        int implementations,
        @Schema(description = "是否已导入为套件（按 dataset + name + version 匹配）", example = "true")
        boolean imported,
        @Schema(description = "已导入套件的 ID；未导入时省略", example = "1")
        Long suiteId,
        @Schema(description = "检查项列表：suite.yaml、golden、查询实现、rules.yaml、engines/*.yaml、bootstrap.yaml 与导入状态")
        List<Check> checks,
        @Schema(description = "缺失文件列表，最多 12 条；完整数量见 missingTotal")
        List<String> missing,
        @Schema(description = "缺失文件总数", example = "0")
        int missingTotal
) {

    /**
     * @param status {@code OK} / {@code PARTIAL} / {@code MISSING} / {@code ERROR}
     */
    @Schema(description = "单个检查项的结果")
    public record Check(
            @Schema(description = "检查项名称", example = "suite.yaml")
            String label,
            @Schema(description = "检查结果：OK / PARTIAL / MISSING / ERROR / WARN（尚未导入为 WARN）", example = "OK")
            String status,
            @Schema(description = "面向人的说明", example = "17 用例 · 33 实现 · v20261202")
            String detail) {
    }
}

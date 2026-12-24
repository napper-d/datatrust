package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 触发一次运行。所有字段可选：
 * <ul>
 *   <li>{@code suiteId} 缺省时取最近导入的套件</li>
 *   <li>{@code trigger} 缺省 {@code MANUAL}，允许 {@code MANUAL / CI / CONTRACT_CHANGE}</li>
 *   <li>{@code contractVersion} 缺省取套件版本</li>
 * </ul>
 */
@Schema(description = "触发一次运行的请求体；所有字段可省略，整个请求体也可省略")
public record CreateRunRequest(
        @Schema(description = "套件 ID；省略时取最近导入的套件", example = "1")
        Long suiteId,
        @Schema(description = "触发方式：MANUAL（默认）/ CI / CONTRACT_CHANGE", example = "MANUAL")
        String trigger,
        @Schema(description = "契约版本；省略时取套件版本", example = "20261202")
        String contractVersion,
        @Schema(description = "被测系统构建标识（展示用）", example = "local")
        String sutBuild,
        @Schema(description = "被测系统提交号（展示用）", example = "2688ebd")
        String sutCommit
) {
}

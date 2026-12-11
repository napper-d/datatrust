package com.example.datatrust.web.dto;

/**
 * 触发一次运行。所有字段可选：
 * <ul>
 *   <li>{@code suiteId} 缺省时取最近导入的套件</li>
 *   <li>{@code trigger} 缺省 {@code MANUAL}，允许 {@code MANUAL / CI / CONTRACT_CHANGE}</li>
 *   <li>{@code contractVersion} 缺省取套件版本</li>
 * </ul>
 */
public record CreateRunRequest(
        Long suiteId,
        String trigger,
        String contractVersion,
        String sutBuild,
        String sutCommit
) {
}

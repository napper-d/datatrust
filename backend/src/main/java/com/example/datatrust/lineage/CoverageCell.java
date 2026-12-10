package com.example.datatrust.lineage;

/**
 * 覆盖矩阵中的一个格子：某条契约在某引擎上是否有实现、最近结果如何。
 *
 * @param covered  是否有实现
 * @param status   最近一次结果状态；未实现时为 {@code MISSING}
 * @param resultId 最近一次结果 ID，可为 null
 */
public record CoverageCell(boolean covered, String status, Long resultId) {
}

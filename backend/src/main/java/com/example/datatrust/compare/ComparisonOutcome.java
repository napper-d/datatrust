package com.example.datatrust.compare;

/**
 * 一次比较的结果。
 *
 * @param pass       是否一致
 * @param resultHash 归一化后的结果哈希，可用于跨引擎快速判等
 * @param diff       差异明细；一致时为空 Diff
 * @param elapsedMs  比较耗时
 */
public record ComparisonOutcome(
        boolean pass,
        String resultHash,
        Diff diff,
        long elapsedMs
) {
}

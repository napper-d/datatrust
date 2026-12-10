package com.example.datatrust.suite;

import java.time.Instant;

/**
 * 运行进度。{@code completed/total} 单调递增。
 */
public record RunProgress(
        long runId,
        RunState state,
        int completed,
        int total,
        Instant updatedAt
) {
}

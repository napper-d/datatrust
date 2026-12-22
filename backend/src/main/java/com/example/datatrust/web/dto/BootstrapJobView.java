package com.example.datatrust.web.dto;

import java.time.Instant;
import java.util.List;

/** 一次一键装载任务的进度与日志。 */
public record BootstrapJobView(
        String jobId,
        String packId,
        String status,
        Integer exitCode,
        Instant startedAt,
        Instant finishedAt,
        String dataDir,
        String etlRepo,
        List<String> steps,
        boolean force,
        List<String> command,
        String log,
        boolean truncated
) {

    public boolean running() {
        return "RUNNING".equals(status);
    }
}

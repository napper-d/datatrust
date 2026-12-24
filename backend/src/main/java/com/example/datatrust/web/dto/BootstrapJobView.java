package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** 一次一键装载任务的进度与日志。 */
@Schema(description = "一次一键装载任务的状态与日志；任务只保存在内存里，后端重启后历史任务不可查")
public record BootstrapJobView(
        @Schema(description = "任务 ID，形如 boot-xxxxxxxx", example = "boot-3f9a1c2e")
        String jobId,
        @Schema(description = "契约包目录名", example = "movie-dw")
        String packId,
        @Schema(description = "任务状态：RUNNING / SUCCEEDED / FAILED", example = "RUNNING")
        String status,
        @Schema(description = "装载进程退出码；任务结束前省略", example = "0")
        Integer exitCode,
        @Schema(description = "开始时间（UTC，ISO-8601）", example = "2026-12-24T02:10:00Z")
        Instant startedAt,
        @Schema(description = "结束时间（UTC，ISO-8601）；任务结束前省略", example = "2026-12-24T02:11:20Z")
        Instant finishedAt,
        @Schema(description = "本次使用的数据目录（绝对路径）", example = "C:/work/etl-repo")
        String dataDir,
        @Schema(description = "本次使用的 ETL 仓库目录（绝对路径）", example = "C:/work/etl-repo")
        String etlRepo,
        @Schema(description = "本次执行的步骤 ID 列表", example = "[\"postgres\",\"neo4j\",\"hive\"]")
        List<String> steps,
        @Schema(description = "是否透传了 --force", example = "false")
        boolean force,
        @Schema(description = "实际执行的命令（程序与参数列表）",
                example = "[\"python\",\"-X\",\"utf8\",\"-B\",\"scripts/run_bootstrap.py\",\"--pack\",\"movie-dw\"]")
        List<String> command,
        @Schema(description = "装载日志；只保留尾部 200000 个字符，超出时 truncated=true", example = "[postgres] OK\n[neo4j] OK\n[hive] OK\n")
        String log,
        @Schema(description = "日志是否因超过 200000 字符被截断", example = "false")
        boolean truncated
) {

    public boolean running() {
        return "RUNNING".equals(status);
    }
}

package com.example.datatrust.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 页面一键装载（{@code bootstrap.yaml}）与原生对话框的运行参数。
 *
 * @param python         运行 {@code scripts/run_bootstrap.py} 的 Python 可执行文件
 * @param powershell     PowerShell 可执行文件（hive/neo4j loader 与原生对话框使用）
 * @param dataDir        默认数据目录（空表示由用户输入或环境变量决定）
 * @param etlRepo        默认 ETL 仓库目录（空表示由用户输入或环境变量决定）
 * @param timeoutSeconds 原生对话框最长等待秒数
 */
@ConfigurationProperties(prefix = "datatrust.bootstrap")
public record BootstrapProperties(
        String python,
        String powershell,
        String dataDir,
        String etlRepo,
        Integer timeoutSeconds
) {

    public BootstrapProperties {
        python = python == null || python.isBlank() ? "python" : python.trim();
        powershell = powershell == null || powershell.isBlank() ? "powershell" : powershell.trim();
        dataDir = dataDir == null ? "" : dataDir.trim();
        etlRepo = etlRepo == null ? "" : etlRepo.trim();
        timeoutSeconds = timeoutSeconds == null || timeoutSeconds <= 0 ? 180 : timeoutSeconds;
    }
}

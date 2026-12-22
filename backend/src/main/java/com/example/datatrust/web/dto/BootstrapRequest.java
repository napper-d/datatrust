package com.example.datatrust.web.dto;

/** 启动一键装载的请求体。所有字段可省略：空目录沿用环境变量默认值，空步骤表示执行全部。 */
public record BootstrapRequest(
        String dataDir,
        String etlRepo,
        java.util.List<String> steps,
        Boolean force
) {
}

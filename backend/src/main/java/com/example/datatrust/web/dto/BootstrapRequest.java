package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 启动一键装载的请求体。所有字段可省略：空目录沿用环境变量默认值，空步骤表示执行全部。 */
@Schema(description = "启动一键装载的请求体；可整体省略，所有字段可省略")
public record BootstrapRequest(
        @Schema(description = "数据目录（含 data/sample.sqlite 的目录）；省略时沿用配置默认值，相对路径按仓库根解析且必须已存在",
                example = "C:/work/etl-repo")
        String dataDir,
        @Schema(description = "ETL 仓库目录；省略时沿用配置默认值，相对路径按仓库根解析且必须已存在", example = "C:/work/etl-repo")
        String etlRepo,
        @Schema(description = "要执行的步骤 ID 列表（取自装载计划的 steps[].id）；省略或为空表示执行全部步骤",
                example = "[\"postgres\",\"neo4j\"]")
        java.util.List<String> steps,
        @Schema(description = "是否透传 --force；省略为 false", example = "false")
        Boolean force
) {
}

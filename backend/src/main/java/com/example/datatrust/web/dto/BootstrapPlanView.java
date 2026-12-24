package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * 一个契约包的一键装载计划（只读）。
 *
 * @param available      是否存在可解析的 {@code bootstrap.yaml}
 * @param message        不可用时的原因
 * @param latestJob      该 pack 最近一次装载任务（没有则为 null）
 */
@Schema(description = "契约包的一键装载计划（只读）；available=false 时 steps 为空并在 message 说明原因")
public record BootstrapPlanView(
        @Schema(description = "契约包目录名", example = "movie-dw")
        String packId,
        @Schema(description = "是否存在可解析的 packs/<id>/bootstrap.yaml", example = "true")
        boolean available,
        @Schema(description = "bootstrap.yaml 中的描述", example = "重建三引擎抽样验收环境（PG movie_dw_sample、Neo4j sample 图、Spark/Hive movie_dw）")
        String description,
        @Schema(description = "可执行的装载步骤列表；available=false 时为空数组")
        List<Step> steps,
        @Schema(description = "默认数据目录（来自后端配置）", example = "C:/work/etl-repo")
        String defaultDataDir,
        @Schema(description = "默认 ETL 仓库目录（来自后端配置）", example = "C:/work/etl-repo")
        String defaultEtlRepo,
        @Schema(description = "该契约包最近一次装载任务；没有时省略")
        BootstrapJobView latestJob,
        @Schema(description = "available=false 时的原因说明；可用时省略", example = "未找到 packs/movie-dw/bootstrap.yaml")
        String message
) {

    /**
     * @param loader {@code pg} / {@code hive} / {@code neo4j} / {@code script}
     */
    @Schema(description = "一个装载步骤")
    public record Step(
            @Schema(description = "步骤 ID，启动时用它在 steps 中筛选", example = "postgres")
            String id,
            @Schema(description = "加载器类型：pg / hive / neo4j / script", example = "pg")
            String loader,
            @Schema(description = "步骤说明", example = "重建 movie_dw_sample 并导入 sample.sqlite（10 张基础表 + 3 张派生表）")
            String description) {
    }
}

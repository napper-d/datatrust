package com.example.datatrust.web.dto;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** 引擎列表项。{@code config} 只含非敏感字段，密码是占位符。 */
@Schema(description = "已注册的查询引擎；config 只含非敏感字段，密码保存占位符原文（passwordRef）")
public record EngineView(
        @Schema(description = "引擎记录 ID", example = "1")
        Long id,
        @Schema(description = "引擎名（pack 中 engines/*.yaml 的 engine.name）", example = "postgres")
        String name,
        @Schema(description = "引擎类型：JDBC / HIVE / NEO4J 等", example = "JDBC")
        String type,
        @Schema(description = "查询语言：SQL / CYPHER", example = "SQL")
        String language,
        @Schema(description = "是否启用；pack 中声明的引擎注册后为 true", example = "true")
        boolean enabled,
        @Schema(description = "非敏感配置：dataset、dialect、url / uri、username、passwordRef、readOnly、timeoutMs、maxRows、owner",
                type = "object",
                example = "{\"dataset\":\"movie_dw_sample\",\"dialect\":\"postgres\","
                        + "\"url\":\"jdbc:postgresql://localhost:5432/movie_dw_sample\",\"username\":\"datatrust\","
                        + "\"passwordRef\":\"${POSTGRES_PASSWORD}\",\"owner\":\"M2\",\"readOnly\":true,"
                        + "\"timeoutMs\":60000,\"maxRows\":10000}")
        JsonNode config,
        @Schema(description = "首次注册时间（UTC，ISO-8601）", example = "2026-12-23T08:00:00Z")
        Instant createdAt
) {
}

package com.example.datatrust.executor.spi;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 一次查询执行的输入。
 *
 * <p>契约 v0.1：字段只增不改；新增字段必须提供默认值。
 *
 * @param caseId     用例编号，例如 {@code B01}
 * @param engine     目标引擎名（{@code engine_profile.name}，例如 {@code postgres}）
 * @param language   查询语言（字符串，例如 {@code SQL} / {@code CYPHER}）
 * @param body       查询正文（SQL 或 Cypher）
 * @param parameters 绑定参数，值允许为 {@code null}
 * @param timeoutMs  超时时间，毫秒
 * @param maxRows    最大返回行数，0 表示使用平台默认值
 */
public record QueryRequest(
        String caseId,
        String engine,
        String language,
        String body,
        Map<String, Object> parameters,
        int timeoutMs,
        int maxRows
) {

    public QueryRequest {
        Objects.requireNonNull(caseId, "caseId");
        Objects.requireNonNull(engine, "engine");
        Objects.requireNonNull(language, "language");
        Objects.requireNonNull(body, "body");
        // 参数值可能为 null，因此不能用 Map.copyOf。
        parameters = parameters == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(parameters));
    }
}

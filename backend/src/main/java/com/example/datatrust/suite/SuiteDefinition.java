package com.example.datatrust.suite;

import java.util.List;
import java.util.Map;

/**
 * {@code suite.yaml} 的解析结果。只描述契约，不接触数据库。
 *
 * <p>字段含义见 {@code docs/contracts.md} §3。解析与校验由 {@link SuiteYamlParser} 完成，
 * 落库由 {@link SuiteImportService} 完成。
 */
public record SuiteDefinition(
        String id,
        String dataset,
        String version,
        String description,
        Defaults defaults,
        List<CaseDef> cases,
        String rawYaml
) {

    /** 全部用例的实现总数，例如 33。 */
    public int implementationCount() {
        return cases.stream().mapToInt(c -> c.implementations().size()).sum();
    }

    public record Defaults(double tolerance, String severity, int timeoutMs, int maxRows) {

        public static Defaults standard() {
            return new Defaults(1e-6, "HIGH", 60_000, 10_000);
        }
    }

    /**
     * 一条查询契约。
     *
     * @param params         查询参数，原样保存，比较层不解释
     * @param output         输出列名，顺序有意义
     * @param key            行标识列，用于跨引擎并排定位；空表示整个结果只有一行
     * @param golden         相对 pack 目录的 golden 路径
     * @param goldenVariants 同一用例的其它 golden，例如 {@code {quarter: golden/B03.quarter.json}}
     */
    public record CaseDef(
            String queryId,
            String title,
            String tier,
            String severity,
            List<String> owners,
            Map<String, Object> params,
            List<String> output,
            List<String> key,
            String golden,
            Map<String, String> goldenVariants,
            List<Implementation> implementations
    ) {
    }

    /**
     * 一条引擎实现。
     *
     * @param engine   postgres / hive / neo4j
     * @param language SQL / CYPHER
     * @param file     相对 pack 目录的查询文件路径
     */
    public record Implementation(String engine, String language, String file) {
    }
}

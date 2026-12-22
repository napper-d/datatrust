package com.example.datatrust.web.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/**
 * 套件里的一条查询契约，供前端目录、覆盖矩阵与运行详情使用。
 *
 * @param engines        该用例声明的引擎实现，例如 {@code [postgres, hive, neo4j]}
 * @param implementations 实现项数量，用于 Gate 覆盖率口径
 * @param tables         契约读取的逻辑输入表（来自 suite.yaml 的 tables）
 */
public record QueryCaseView(
        long id,
        String queryId,
        String title,
        String tier,
        String severity,
        List<String> engines,
        List<String> owners,
        List<String> output,
        String golden,
        int implementations,
        JsonNode params,
        List<String> tables
) {
}

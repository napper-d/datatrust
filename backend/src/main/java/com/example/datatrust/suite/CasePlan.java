package com.example.datatrust.suite;

import com.example.datatrust.compare.CompareOptions;
import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.executor.spi.QueryRequest;

/**
 * 一条「用例 × 引擎」的完整执行计划：查询正文、绑定参数、超时与行数上限、标准答案、比较选项。
 *
 * <p>由 {@link CasePlanner} 生成，{@link CaseRunner} 消费。计划本身不访问数据库，可以安全传递。
 *
 * @param queryCaseId {@code query_case.id}，写结果时直接使用，避免再按 queryId 反查
 */
public record CasePlan(
        long queryCaseId,
        String caseId,
        String engine,
        EngineType engineType,
        QueryRequest request,
        GoldenCase golden,
        CompareOptions options
) {
}

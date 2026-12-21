package com.example.datatrust.executor.fixture;

import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.executor.spi.QueryExecutionException;

/**
 * 回放模式下没有对应的 recorded fixture。
 *
 * <p>这不是执行错误：{@code CaseRunner} 会把它记成 {@code SKIPPED}，
 * 而不是用 golden 或空结果顶上，也不是 {@code ERROR}。
 */
public class FixtureMissingException extends QueryExecutionException {

    public FixtureMissingException(String caseId, EngineType engine, String message) {
        super(caseId, engine, message, null);
    }
}

package com.example.datatrust.executor.spi;

/**
 * 查询执行失败。保留用例与引擎信息，便于写入 test_result 与问题单。
 */
public class QueryExecutionException extends RuntimeException {

    private final String caseId;
    private final EngineType engine;

    public QueryExecutionException(String caseId, EngineType engine, String message, Throwable cause) {
        super("case=" + caseId + ", engine=" + engine + ": " + message, cause);
        this.caseId = caseId;
        this.engine = engine;
    }

    public String caseId() {
        return caseId;
    }

    public EngineType engine() {
        return engine;
    }
}

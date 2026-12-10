package com.example.datatrust.testsupport;

import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.example.datatrust.executor.spi.QueryExecutor;
import com.example.datatrust.executor.spi.QueryRequest;
import com.example.datatrust.executor.spi.QueryResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 测试替身：按 caseId 返回预置结果或抛出预置异常。
 *
 * <p>用途：M3 在没有真实数据库时验证编排；M1 在没有执行器时验证端到端链路。
 */
public class FakeQueryExecutor implements QueryExecutor {

    private final EngineType engineType;
    private final Map<String, QueryResult> results = new LinkedHashMap<>();
    private final Map<String, RuntimeException> failures = new LinkedHashMap<>();
    private final List<QueryRequest> requests = new ArrayList<>();

    public FakeQueryExecutor(EngineType engineType) {
        this.engineType = engineType;
    }

    public FakeQueryExecutor respond(String caseId, QueryResult result) {
        results.put(caseId, result);
        return this;
    }

    public FakeQueryExecutor fail(String caseId, RuntimeException failure) {
        failures.put(caseId, failure);
        return this;
    }

    @Override
    public EngineType engineType() {
        return engineType;
    }

    @Override
    public QueryResult execute(QueryRequest request) {
        requests.add(request);
        RuntimeException failure = failures.get(request.caseId());
        if (failure != null) {
            throw failure;
        }
        QueryResult result = results.get(request.caseId());
        if (result == null) {
            throw new QueryExecutionException(
                    request.caseId(), engineType, "no fake result configured", null);
        }
        return result;
    }

    public List<QueryRequest> requests() {
        return List.copyOf(requests);
    }

    public static QueryResult rows(List<String> columns, List<List<Object>> rows) {
        return new QueryResult(columns, rows, 1L, false);
    }
}

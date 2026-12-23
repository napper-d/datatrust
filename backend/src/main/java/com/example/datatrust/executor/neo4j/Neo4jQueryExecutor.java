package com.example.datatrust.executor.neo4j;

import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.example.datatrust.executor.spi.QueryExecutor;
import com.example.datatrust.executor.spi.QueryParameters;
import com.example.datatrust.executor.spi.QueryRequest;
import com.example.datatrust.executor.spi.QueryResult;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.neo4j.driver.AccessMode;
import org.neo4j.driver.Driver;
import org.neo4j.driver.SessionConfig;
import org.neo4j.driver.TransactionConfig;
import org.neo4j.driver.exceptions.AuthenticationException;
import org.neo4j.driver.exceptions.Neo4jException;
import org.neo4j.driver.exceptions.ServiceUnavailableException;
import org.neo4j.driver.summary.QueryType;
import org.springframework.stereotype.Component;

/**
 * Neo4j 执行器：连接参数按 {@code request.engine()} 从 {@code engine_profile} 读取。
 *
 * <p>Cypher 中的 {@code $name} 参数若在 YAML 中缺省（可选筛选），统一补 {@code null}，
 * 不再按 caseId 硬编码参数名。
 */
@Component
public class Neo4jQueryExecutor implements QueryExecutor {
    private final Neo4jConnections connections;
    private final ExecutorProperties defaults;

    public Neo4jQueryExecutor(Neo4jConnections connections, ExecutorProperties defaults) {
        this.connections = connections;
        this.defaults = defaults;
    }

    @Override
    public String engineType() {
        return "NEO4J";
    }

    @Override
    public QueryResult execute(QueryRequest request) {
        return run(request, false);
    }

    public void explain(QueryRequest request) {
        run(request, true);
    }

    private QueryResult run(QueryRequest request, boolean explainOnly) {
        String engine = request.engine() == null ? "" : request.engine().trim().toLowerCase();
        if (!"CYPHER".equalsIgnoreCase(request.language().trim())) {
            throw new QueryExecutionException(request.caseId(), engine, "Expected Neo4j Cypher", null);
        }
        int limit = request.maxRows() > 0 ? request.maxRows() : defaults.maxRows();
        int timeout = request.timeoutMs() > 0 ? request.timeoutMs() : defaults.defaultTimeoutMs();
        var sessionConfig = SessionConfig.builder().withDefaultAccessMode(AccessMode.READ)
                .withFetchSize(Math.min(limit, 1000)).build();
        var config = TransactionConfig.builder().withTimeout(Duration.ofMillis(timeout)).build();
        long start = System.nanoTime();
        // Use the database parser instead of scanning for keywords in strings/comments.
        // Never commit a query transaction, including on truncation and exceptions.
        try {
            Driver driver = connections.driver(engine);
            try (var session = driver.session(sessionConfig); var tx = session.beginTransaction(config)) {
                Map<String, Object> params = QueryParameters.cypher(request.body(), request.parameters());
                var plan = tx.run("EXPLAIN\n" + request.body(), params).consume();
                if (plan.queryType() != QueryType.READ_ONLY) {
                    throw new IllegalArgumentException("Only read-only Cypher is allowed");
                }
                if (explainOnly) {
                    tx.rollback();
                    return new QueryResult(List.of(), List.of(), (System.nanoTime() - start) / 1_000_000, false);
                }
                var result = tx.run(request.body(), params);
                var columns = result.keys();
                var rows = new ArrayList<List<Object>>();
                while (rows.size() < limit && result.hasNext()) {
                    var row = result.next();
                    rows.add(row.values().stream().map(v -> GraphNormalizer.cell(v.asObject())).toList());
                }
                boolean truncated = result.hasNext();
                tx.rollback();
                return new QueryResult(columns, rows, (System.nanoTime() - start) / 1_000_000, truncated);
            }
        } catch (QueryExecutionException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw failure(request.caseId(), engine, ex);
        }
    }

    static QueryExecutionException failure(String caseId, String engine, RuntimeException ex) {
        String code = switch (ex) {
            case AuthenticationException ignored -> "NEO4J_AUTH";
            case ServiceUnavailableException ignored -> "NEO4J_CONNECTION";
            case Neo4jException driverError -> driverError.code();
            default -> "NEO4J_QUERY";
        };
        return new QueryExecutionException(caseId, engine, code + ": " + ex.getMessage(), ex);
    }
}

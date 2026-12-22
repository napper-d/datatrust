package com.example.datatrust.executor.neo4j;

import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.example.datatrust.executor.spi.QueryExecutor;
import com.example.datatrust.executor.spi.QueryLanguage;
import com.example.datatrust.executor.spi.QueryRequest;
import com.example.datatrust.executor.spi.QueryResult;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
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

@Component
public class Neo4jQueryExecutor implements QueryExecutor {
    private final Driver driver;
    private final ExecutorProperties defaults;

    public Neo4jQueryExecutor(Driver driver, ExecutorProperties defaults) {
        this.driver = driver;
        this.defaults = defaults;
    }

    @Override
    public EngineType engineType() {
        return EngineType.NEO4J;
    }

    @Override
    public void explain(QueryRequest request) {
        run(request,true);
    }

    @Override
    public QueryResult execute(QueryRequest request) {
        return run(request,false);
    }

    private QueryResult run(QueryRequest request, boolean explainOnly) {
        if (request.engine() != engineType() || request.language() != QueryLanguage.CYPHER) {
            throw new QueryExecutionException(request.caseId(), engineType(), "Expected Neo4j Cypher", null);
        }
        int limit = request.maxRows() > 0 ? request.maxRows() : defaults.maxRows();
        int timeout = request.timeoutMs() > 0 ? request.timeoutMs() : defaults.defaultTimeoutMs();
        var sessionConfig = SessionConfig.builder().withDefaultAccessMode(AccessMode.READ)
                .withFetchSize(Math.min(limit, 1000)).build();
        var config = TransactionConfig.builder().withTimeout(Duration.ofMillis(timeout)).build();
        long start = System.nanoTime();
        // Use the database parser instead of scanning for keywords in strings/comments.
        // Never commit a query transaction, including on truncation and exceptions.
        try (var session = driver.session(sessionConfig); var tx = session.beginTransaction(config)) {
            var params = parameters(request);
            var plan = tx.run("EXPLAIN\n" + request.body(), params).consume();
            if (plan.queryType() != QueryType.READ_ONLY) {
                throw new IllegalArgumentException("Only read-only Cypher is allowed");
            }
            if (explainOnly) {
                tx.rollback();
                return new QueryResult(List.of(),List.of(),0,false);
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
        } catch (RuntimeException ex) {
            throw failure(request.caseId(), ex);
        }
    }

    private static Map<String, Object> parameters(QueryRequest request) {
        var params = new HashMap<>(request.parameters());
        // Optional filters in movie-dw are omitted in YAML, while Cypher requires a bound null.
        switch (request.caseId()) {
            case "B06", "B07" -> {
                params.putIfAbsent("person_id", null);
                params.putIfAbsent("person_name", null);
            }
            case "B08", "B09", "S03" -> params.putIfAbsent("genre_id", null);
            case "S01" -> {
                params.putIfAbsent("entity_id", null);
                params.putIfAbsent("tconst", null);
            }
            default -> { }
        }
        return params;
    }

    static QueryExecutionException failure(String caseId, RuntimeException ex) {
        String code = switch (ex) {
            case AuthenticationException ignored -> "NEO4J_AUTH";
            case ServiceUnavailableException ignored -> "NEO4J_CONNECTION";
            case Neo4jException driverError -> driverError.code();
            default -> "NEO4J_QUERY";
        };
        return new QueryExecutionException(caseId, EngineType.NEO4J, code + ": " + ex.getMessage(), ex);
    }
}

package com.example.datatrust.executor.postgres;

import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.example.datatrust.executor.spi.QueryExecutor;
import com.example.datatrust.executor.spi.QueryLanguage;
import com.example.datatrust.executor.spi.QueryRequest;
import com.example.datatrust.executor.spi.QueryResult;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.PreparedStatementCallback;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.stereotype.Component;

@Component
public final class PostgresQueryExecutor implements QueryExecutor {
    private static final Pattern QUERY = Pattern.compile(
            "(?is)\\A(?:\\s+|--[^\\r\\n]*|/\\*.*?\\*/)*(?:SELECT|WITH)\\b");
    private final PostgresConnections connections;
    private final ExecutorProperties defaults;

    PostgresQueryExecutor(PostgresConnections connections, ExecutorProperties defaults) {
        this.connections = connections;
        this.defaults = defaults;
    }

    @Override
    public EngineType engineType() {
        return EngineType.POSTGRES;
    }

    @Override
    public void explain(QueryRequest request) {
        String sql = request.body().strip();
        if (request.engine()!=engineType() || !QUERY.matcher(sql).find() || sql.contains(";"))
            throw new IllegalArgumentException("只允许单条只读查询。");
        connections.read(request.caseId(), request.timeoutMs(), connection -> {
            try (var statement = connection.prepareStatement("EXPLAIN " + sql)) {
                statement.executeQuery().close();
            }
            return null;
        });
    }

    @Override
    public QueryResult execute(QueryRequest request) {
        long start = System.nanoTime();
        if (request.engine() != engineType() || request.language() != QueryLanguage.SQL) {
            throw new QueryExecutionException(request.caseId(), engineType(), "需要 PostgreSQL SQL 请求", null);
        }
        String sql = request.body().strip();
        if (sql.endsWith(";")) {
            sql = sql.substring(0, sql.length() - 1);
        }
        // 仅接收 pack 中的单条查询。数据库只读事务还会拒绝 WITH 中的写操作。
        if (!QUERY.matcher(sql).find() || sql.contains(";")) {
            throw new QueryExecutionException(request.caseId(), engineType(), "只允许单条 SELECT 或 WITH 查询", null);
        }
        int max = request.maxRows() > 0 ? request.maxRows() : defaults.maxRows();
        String query = sql;
        return connections.read(request.caseId(), request.timeoutMs(), connection -> {
            var jdbc = new NamedParameterJdbcTemplate(new SingleConnectionDataSource(connection, true));
            return jdbc.execute(query, request.parameters(), (PreparedStatementCallback<QueryResult>)
                    statement -> collect(statement, max, start));
        });
    }

    private static QueryResult collect(PreparedStatement statement, int max, long start) throws SQLException {
        // 多取一行，区分“刚好达到上限”和“确实存在被截断的行”。
        statement.setMaxRows(max == Integer.MAX_VALUE ? max : max + 1);
        try (var result = statement.executeQuery()) {
            var metadata = result.getMetaData();
            int width = metadata.getColumnCount();
            List<String> columns = new ArrayList<>(width);
            for (int i = 1; i <= width; i++) {
                columns.add(metadata.getColumnLabel(i));
            }
            List<List<Object>> rows = new ArrayList<>();
            while (rows.size() < max && result.next()) {
                List<Object> row = new ArrayList<>(width);
                for (int i = 1; i <= width; i++) {
                    row.add(result.getObject(i));
                }
                rows.add(row);
            }
            boolean truncated = rows.size() == max && result.next();
            return new QueryResult(columns, rows, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start), truncated);
        }
    }
}

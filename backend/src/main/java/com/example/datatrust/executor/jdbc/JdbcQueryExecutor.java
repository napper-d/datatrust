package com.example.datatrust.executor.jdbc;

import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.example.datatrust.executor.spi.QueryExecutor;
import com.example.datatrust.executor.spi.QueryParameters;
import com.example.datatrust.executor.spi.QueryRequest;
import com.example.datatrust.executor.spi.QueryResult;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.PreparedStatementCallback;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.stereotype.Component;

/**
 * 通用 JDBC 查询执行器（{@code type: JDBC}）。
 *
 * <p>不绑定任何具体引擎名或数据库产品：连接参数全部来自目标 {@code engine_profile}。
 * 查询文件里的命名参数按 {@code :name} 绑定，未在参数表中给出的可选参数统一补 {@code null}。
 * 只接受单条 SELECT / WITH 查询；PostgreSQL 由连接层强制只读事务，其它数据库依赖连接只读标记。
 */
@Component
public final class JdbcQueryExecutor implements QueryExecutor {

    private static final Pattern QUERY = Pattern.compile(
            "(?is)\\A(?:\\s+|--[^\\r\\n]*|/\\*.*?\\*/)*(?:SELECT|WITH)\\b");

    private final JdbcConnections connections;
    private final ExecutorProperties defaults;

    public JdbcQueryExecutor(JdbcConnections connections, ExecutorProperties defaults) {
        this.connections = connections;
        this.defaults = defaults;
    }

    @Override
    public String engineType() {
        return "JDBC";
    }

    @Override
    public QueryResult execute(QueryRequest request) {
        long start = System.nanoTime();
        if (!"SQL".equalsIgnoreCase(request.language().trim())) {
            throw new QueryExecutionException(request.caseId(), request.engine(),
                    "JDBC 执行器只支持 SQL 请求，收到 " + request.language(), null);
        }
        String sql = request.body().strip();
        if (sql.endsWith(";")) {
            sql = sql.substring(0, sql.length() - 1);
        }
        // 仅接收 pack 中的单条查询。PostgreSQL 只读事务还会拒绝 WITH 中的写操作。
        if (!QUERY.matcher(sql).find() || sql.contains(";")) {
            throw new QueryExecutionException(request.caseId(), request.engine(),
                    "只允许单条 SELECT 或 WITH 查询", null);
        }
        int max = request.maxRows() > 0 ? request.maxRows() : defaults.maxRows();
        String query = sql;
        Map<String, Object> parameters = QueryParameters.sql(query, request.parameters());
        return connections.read(request.engine(), request.caseId(), request.timeoutMs(), connection -> {
            var jdbc = new NamedParameterJdbcTemplate(new SingleConnectionDataSource(connection, true));
            return jdbc.execute(query, parameters, (PreparedStatementCallback<QueryResult>)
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

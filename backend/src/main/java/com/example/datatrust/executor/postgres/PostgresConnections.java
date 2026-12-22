package com.example.datatrust.executor.postgres;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import java.sql.Connection;
import java.sql.SQLException;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** 首次查询时读取已注册的引擎配置，独立于平台元数据库的连接池。 */
@Component
public final class PostgresConnections {
    private final EngineProfileRepository profiles;
    private final ObjectMapper json;
    private final Environment environment;
    private final ExecutorProperties defaults;
    private HikariDataSource pool;

    public PostgresConnections(EngineProfileRepository profiles, ObjectMapper json,
                           Environment environment, ExecutorProperties defaults) {
        this.profiles = profiles;
        this.json = json;
        this.environment = environment;
        this.defaults = defaults;
    }

    private synchronized HikariDataSource pool() throws SQLException, JsonProcessingException {
        if (pool != null) {
            return pool;
        }
        var profile = profiles.findByName("postgres").filter(EngineProfile::isEnabled)
                .orElseThrow(() -> new SQLException("PostgreSQL 引擎未注册或已禁用"));
        var config = json.readTree(profile.getConfig());
        String url = config.path("url").asText("");
        String user = config.path("username").asText("");
        String ref = config.path("passwordRef").asText("");
        if (!url.startsWith("jdbc:postgresql:") || user.isBlank() || !ref.equals("${POSTGRES_PASSWORD}")) {
            throw new SQLException("请检查 PostgreSQL 的 url、username、passwordRef");
        }
        var settings = new HikariConfig();
        settings.setPoolName("datatrust-postgres-query");
        settings.setJdbcUrl(url);
        settings.setUsername(user);
        String password = environment.getProperty("POSTGRES_PASSWORD");
        if (password == null || password.isBlank()) {
            password = environment.getRequiredProperty("datatrust.target.postgres-password");
        }
        settings.setPassword(password);
        settings.setReadOnly(true);
        settings.setAutoCommit(false);
        settings.setMinimumIdle(0);
        settings.setMaximumPoolSize(4);
        settings.setConnectionTimeout(10_000);
        pool = new HikariDataSource(settings);
        return pool;
    }

    @FunctionalInterface
    public interface Read<T> {
        T run(Connection connection) throws SQLException;
    }

    public <T> T read(String caseId, int timeoutMs, Read<T> operation) {
        int limit = timeoutMs > 0 ? timeoutMs : defaults.defaultTimeoutMs();
        try (Connection connection = pool().getConnection()) {
            try {
                // 使用事务级设置，毫秒级超时不会泄漏到下一位连接使用者。
                try (var statement = connection.createStatement()) {
                    statement.execute("SET TRANSACTION READ ONLY");
                    statement.execute("SET LOCAL statement_timeout = " + limit);
                }
                return operation.run(connection);
            } finally {
                connection.rollback();
            }
        } catch (Exception failure) {
            Throwable cause = failure;
            while (cause.getCause() != null && !(cause instanceof SQLException)) {
                cause = cause.getCause();
            }
            String message = "PostgreSQL 查询失败，请检查连接、参数和引擎配置";
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                message = switch (sql.getSQLState()) {
                    case "57014" -> "语句超时或取消（" + limit + " ms）";
                    case "25006" -> "只读事务禁止写入";
                    default -> "PostgreSQL 错误 SQLState=" + sql.getSQLState();
                };
            }
            throw new QueryExecutionException(caseId, EngineType.POSTGRES, message, failure);
        }
    }

    @PreDestroy
    public synchronized void close() {
        if (pool != null) {
            pool.close();
            pool = null;
        }
    }
}

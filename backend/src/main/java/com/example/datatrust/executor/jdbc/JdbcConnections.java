package com.example.datatrust.executor.jdbc;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.config.EnvPlaceholders;
import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 通用 JDBC 连接池：每个 {@code engine_profile} 一个独立的只读 Hikari 池。
 *
 * <p>连接参数全部来自 {@code engine_profile.config}（由 pack 的 {@code engines/*.yaml} 注册）：
 * url / username / passwordRef，占位符统一由 {@link EnvPlaceholders} 解析。
 * PostgreSQL 连接额外设置事务级只读与 {@code statement_timeout}；其它 JDBC 数据库依赖
 * Hikari 的 readOnly 标记与驱动自身能力（只读 SQL 校验仍由执行器负责）。
 */
@Component
public final class JdbcConnections {

    private final EngineProfileRepository profiles;
    private final ObjectMapper json;
    private final EnvPlaceholders placeholders;
    private final ExecutorProperties defaults;
    private final Map<String, Pool> pools = new HashMap<>();

    public JdbcConnections(
            EngineProfileRepository profiles,
            ObjectMapper json,
            EnvPlaceholders placeholders,
            ExecutorProperties defaults) {
        this.profiles = profiles;
        this.json = json;
        this.placeholders = placeholders;
        this.defaults = defaults;
    }

    private synchronized Pool pool(String engineName) throws SQLException, JsonProcessingException {
        String key = normalize(engineName);
        Pool existing = pools.get(key);
        if (existing != null) {
            return existing;
        }
        EngineProfile profile = profiles.findByName(key)
                .filter(EngineProfile::isEnabled)
                .orElseThrow(() -> new SQLException("引擎 " + key + " 未注册或已禁用"));
        JsonNode config = json.readTree(profile.getConfig());
        String url = placeholders.resolve(config.path("url").asText("")).trim();
        String user = placeholders.resolve(config.path("username").asText("")).trim();
        String passwordRef = config.path("passwordRef").asText("");
        if (!url.startsWith("jdbc:") || user.isBlank()) {
            throw new SQLException("请检查引擎 " + key + " 的 url、username、passwordRef");
        }
        String password = placeholders.resolve(passwordRef);
        var settings = new HikariConfig();
        settings.setPoolName("datatrust-jdbc-" + key);
        settings.setJdbcUrl(url);
        settings.setUsername(user);
        settings.setPassword(password);
        settings.setReadOnly(true);
        settings.setAutoCommit(false);
        settings.setMinimumIdle(0);
        settings.setMaximumPoolSize(4);
        settings.setConnectionTimeout(10_000);
        Pool created = new Pool(new HikariDataSource(settings), url.startsWith("jdbc:postgresql:"));
        pools.put(key, created);
        return created;
    }

    @FunctionalInterface
    public interface Read<T> {
        T run(Connection connection) throws SQLException;
    }

    public <T> T read(String engine, String caseId, int timeoutMs, Read<T> operation) {
        String key = normalize(engine);
        int limit = timeoutMs > 0 ? timeoutMs : defaults.defaultTimeoutMs();
        Pool target = null;
        try {
            target = pool(key);
            try (Connection connection = target.dataSource().getConnection()) {
                try {
                    if (target.postgres()) {
                        // 使用事务级设置，毫秒级超时不会泄漏到下一位连接使用者。
                        try (var statement = connection.createStatement()) {
                            statement.execute("SET TRANSACTION READ ONLY");
                            statement.execute("SET LOCAL statement_timeout = " + limit);
                        }
                    }
                    return operation.run(connection);
                } finally {
                    connection.rollback();
                }
            }
        } catch (QueryExecutionException ex) {
            throw ex;
        } catch (Exception failure) {
            Throwable cause = failure;
            while (cause.getCause() != null && !(cause instanceof SQLException)) {
                cause = cause.getCause();
            }
            boolean postgres = target == null || target.postgres();
            String message = postgres
                    ? "PostgreSQL 查询失败，请检查连接、参数和引擎配置"
                    : "JDBC 查询失败，请检查连接、参数和引擎配置";
            if (cause instanceof SQLException sql) {
                if (sql.getSQLState() != null) {
                    message = switch (sql.getSQLState()) {
                        case "57014" -> "语句超时或取消（" + limit + " ms）";
                        case "25006" -> "只读事务禁止写入";
                        default -> (postgres ? "PostgreSQL 错误 SQLState=" : "JDBC 错误 SQLState=")
                                + sql.getSQLState();
                    };
                } else if (sql.getMessage() != null && !sql.getMessage().isBlank()) {
                    message = sql.getMessage();
                }
            }
            throw new QueryExecutionException(caseId, key, message, failure);
        }
    }

    @PreDestroy
    public synchronized void close() {
        pools.values().forEach(pool -> pool.dataSource().close());
        pools.clear();
    }

    private static String normalize(String engine) {
        return engine == null ? "" : engine.trim().toLowerCase(Locale.ROOT);
    }

    private record Pool(HikariDataSource dataSource, boolean postgres) {
    }
}

package com.example.datatrust.executor.hive;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.fixture.FixtureQueryExecutor;
import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.executor.spi.EvidenceSource;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.example.datatrust.executor.spi.QueryExecutor;
import com.example.datatrust.executor.spi.QueryRequest;
import com.example.datatrust.executor.spi.QueryResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * M3 的 Hive / Spark SQL 执行器。
 *
 * <p>连接参数来自 {@code engine_profile} 的 {@code hive} 配置（由 pack 的
 * {@code engines/hive.yaml} 在启动时注册）：url / username / passwordRef / timeoutMs /
 * maxRows / demoMode。{@code demoMode=fixture} 时不连 Hive，直接交给
 * {@link FixtureQueryExecutor} 回放 recorded 结果（证据来源是 RECORDED）；默认 live。
 *
 * <p>live 路径要点：
 * <ul>
 *   <li>只读保护：{@link HiveSql#readOnlySingleStatement(String)} 拒绝非 SELECT/WITH、
 *       多语句和 DML/DDL（Hive JDBC 没有可靠的 per-connection readOnly 开关）；</li>
 *   <li>参数：{@code {name}} 占位符按类型安全字面量渲染，缺省/可空参数为 NULL；</li>
 *   <li>超时：除 {@link Statement#setQueryTimeout(int)} 外，另用守护调度线程到点调用
 *       {@link Statement#cancel()}（部分 Hive JDBC 版本不实现 queryTimeout）；</li>
 *   <li>行数上限：读满 maxRows 后再看一眼是否还有下一行来决定 truncated；</li>
 *   <li>所有 SQLException / 驱动加载失败统一包成 {@link QueryExecutionException}；</li>
 *   <li>只有真正连库执行的结果才标 {@link EvidenceSource#LIVE}。</li>
 * </ul>
 */
@Component
public class HiveQueryExecutor implements QueryExecutor {

    private static final Logger log = LoggerFactory.getLogger(HiveQueryExecutor.class);
    static final String ENGINE_NAME = "hive";
    private static final Pattern ENV_PLACEHOLDER =
            Pattern.compile("\\$\\{([A-Za-z_][A-Za-z0-9_]*)(?::([^}]*))?}");

    private final EngineProfileRepository engines;
    private final ObjectMapper json;
    private final ExecutorProperties defaults;
    private final FixtureQueryExecutor fixtures;
    private final ConnectionOpener connectionOpener;
    private final ScheduledExecutorService timeoutScheduler =
            Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "datatrust-hive-timeout");
                thread.setDaemon(true);
                return thread;
            });

    @Autowired
    public HiveQueryExecutor(
            EngineProfileRepository engines,
            ObjectMapper json,
            ExecutorProperties defaults,
            FixtureQueryExecutor fixtures) {
        this(engines, json, defaults, fixtures, HiveQueryExecutor::openJdbc);
    }

    /** 测试用：注入一个假的 Connection 打开器，不连真实 Hive。 */
    HiveQueryExecutor(
            EngineProfileRepository engines,
            ObjectMapper json,
            ExecutorProperties defaults,
            FixtureQueryExecutor fixtures,
            ConnectionOpener connectionOpener) {
        this.engines = engines;
        this.json = json;
        this.defaults = defaults;
        this.fixtures = fixtures;
        this.connectionOpener = connectionOpener;
    }

    @Override
    public EngineType engineType() {
        return EngineType.HIVE;
    }

    @Override
    public void explain(QueryRequest request) {
        var profile = engines.findByName(ENGINE_NAME).orElseThrow();
        var settings = Settings.load(profile,json,defaults,request);
        if (request.engine()!=engineType() || !"live".equals(settings.demoMode()))
            throw new IllegalArgumentException("预检需要现场引擎。");
        String sql = HiveSql.readOnlySingleStatement(request.body());
        var result = runOnHive(request,settings,"EXPLAIN "+sql);
        for (var row : result.rows()) {
            for (var cell : row) {
                if (String.valueOf(cell).matches("(?is).*(error occurred during query planning|analysisexception|parseexception|error in query).*"))
                    throw new IllegalArgumentException("SPARK_ANALYSIS_FAILED");
            }
        }
    }

    @Override
    public QueryResult execute(QueryRequest request) {
        if (request.engine() != EngineType.HIVE) {
            throw new QueryExecutionException(request.caseId(), EngineType.HIVE,
                    "HiveQueryExecutor 只处理 HIVE 请求，收到 " + request.engine(), null);
        }
        EngineProfile profile = engines.findByName(ENGINE_NAME).orElseThrow(() ->
                new QueryExecutionException(request.caseId(), EngineType.HIVE,
                        "引擎 hive 尚未注册：检查 packs/*/engines/hive.yaml 是否已导入", null));
        Settings settings = Settings.load(profile, json, defaults, request);

        if ("fixture".equals(settings.demoMode())) {
            return fixtures.execute(request);
        }
        if (!"live".equals(settings.demoMode())) {
            throw new QueryExecutionException(request.caseId(), EngineType.HIVE,
                    "hive.yaml 的 demoMode 只能是 live 或 fixture，收到：" + settings.demoMode(), null);
        }

        String rendered;
        String safeSql;
        try {
            rendered = HiveSql.render(request.body(), request.parameters());
            safeSql = HiveSql.readOnlySingleStatement(rendered);
        } catch (IllegalArgumentException ex) {
            throw new QueryExecutionException(request.caseId(), EngineType.HIVE, ex.getMessage(), ex);
        }
        return runOnHive(request, settings, safeSql);
    }

    private QueryResult runOnHive(QueryRequest request, Settings settings, String sql) {
        long startedAt = System.nanoTime();
        AtomicBoolean timedOut = new AtomicBoolean(false);
        ScheduledFuture<?> timeoutTask = null;
        try (Connection connection = connectionOpener.open(settings);
             Statement statement = connection.createStatement()) {
            try {
                connection.setReadOnly(true);
            } catch (SQLException ex) {
                log.debug("Hive JDBC 不支持 setReadOnly，跳过（只读由 SQL 校验保证）：{}", ex.getMessage());
            }
            int seconds = Math.max(1, (int) Math.ceil(settings.timeoutMs() / 1000.0));
            try {
                statement.setQueryTimeout(seconds);
            } catch (SQLException ex) {
                log.debug("Hive JDBC 不支持 setQueryTimeout，使用调度取消兜底：{}", ex.getMessage());
            }
            timeoutTask = timeoutScheduler.schedule(() -> {
                timedOut.set(true);
                try {
                    statement.cancel();
                } catch (SQLException ex) {
                    log.warn("取消超时的 Hive 查询失败（case={}）：{}", request.caseId(), ex.getMessage());
                }
            }, settings.timeoutMs(), TimeUnit.MILLISECONDS);

            try (ResultSet resultSet = statement.executeQuery(sql)) {
                ResultSetMetaData meta = resultSet.getMetaData();
                int columnCount = meta.getColumnCount();
                List<String> columns = new ArrayList<>(columnCount);
                for (int i = 1; i <= columnCount; i++) {
                    String label = meta.getColumnLabel(i);
                    columns.add(label == null || label.isBlank() ? meta.getColumnName(i) : label);
                }
                List<List<Object>> rows = new ArrayList<>();
                boolean truncated = false;
                while (resultSet.next()) {
                    if (rows.size() >= settings.maxRows()) {
                        truncated = true;
                        break;
                    }
                    List<Object> row = new ArrayList<>(columnCount);
                    for (int i = 1; i <= columnCount; i++) {
                        row.add(normalize(resultSet.getObject(i)));
                    }
                    rows.add(row);
                }
                long elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L;
                return new QueryResult(columns, rows, elapsedMs, truncated, EvidenceSource.LIVE);
            } finally {
                if (timeoutTask != null) {
                    timeoutTask.cancel(false);
                }
            }
        } catch (SQLException ex) {
            String message = timedOut.get()
                    ? "Hive 查询超时（" + settings.timeoutMs() + " ms）：" + ex.getMessage()
                    : "Hive 查询失败：" + ex.getMessage();
            throw new QueryExecutionException(request.caseId(), EngineType.HIVE, message, ex);
        } catch (RuntimeException ex) {
            if (ex instanceof QueryExecutionException queryError) {
                throw queryError;
            }
            throw new QueryExecutionException(request.caseId(), EngineType.HIVE,
                    "Hive 查询执行异常：" + ex.getClass().getSimpleName() + ": " + ex.getMessage(), ex);
        } finally {
            if (timeoutTask != null) {
                timeoutTask.cancel(false);
            }
        }
    }

    /** JDBC 值 → 可 JSON 序列化、可被比较层处理的类型。数值保持 Number，不做容差归一化。 */
    static Object normalize(Object value) throws SQLException {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal || value instanceof Number || value instanceof Boolean
                || value instanceof String) {
            return value;
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toInstant().toString();
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate().toString();
        }
        if (value instanceof java.sql.Time time) {
            return time.toLocalTime().toString();
        }
        if (value instanceof byte[] bytes) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        if (value instanceof java.sql.Clob clob) {
            long length = clob.length();
            return clob.getSubString(1, (int) Math.min(length, Integer.MAX_VALUE));
        }
        return value;
    }

    @PreDestroy
    void shutdown() {
        timeoutScheduler.shutdownNow();
    }

    // ------------------------------------------------------------------
    // 引擎配置
    // ------------------------------------------------------------------

    static Connection openJdbc(Settings settings) throws SQLException {
        try {
            Class.forName("org.apache.hive.jdbc.HiveDriver");
        } catch (ClassNotFoundException ex) {
            throw new SQLException("Hive JDBC 驱动不在 classpath：org.apache.hive.jdbc.HiveDriver", ex);
        }
        Properties properties = new Properties();
        if (settings.username() != null) {
            properties.setProperty("user", settings.username());
        }
        if (settings.password() != null) {
            properties.setProperty("password", settings.password());
        }
        return DriverManager.getConnection(settings.url(), properties);
    }

    static String resolvePasswordRef(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        Matcher matcher = ENV_PLACEHOLDER.matcher(raw);
        StringBuilder resolved = new StringBuilder(raw.length());
        while (matcher.find()) {
            String value = System.getenv(matcher.group(1));
            if (value == null) {
                value = matcher.group(2) == null ? "" : matcher.group(2);
            }
            matcher.appendReplacement(resolved, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(resolved);
        return resolved.toString();
    }

    record Settings(String url, String username, String password, int timeoutMs, int maxRows, String demoMode) {

        /** request 可为 null（结构自省只需连接参数）。 */
        static Settings load(EngineProfile profile, ObjectMapper json, ExecutorProperties defaults, QueryRequest request) {
            JsonNode config;
            try {
                config = json.readTree(profile.getConfig());
            } catch (JsonProcessingException ex) {
                throw new IllegalStateException("引擎 hive 的配置不是合法 JSON", ex);
            }
            String url = config.path("url").asText("");
            if (url.isBlank()) {
                throw new IllegalStateException("引擎 hive 的配置缺少 url");
            }
            int configTimeout = config.path("timeoutMs").isNumber()
                    ? config.path("timeoutMs").asInt() : defaults.defaultTimeoutMs();
            int configMaxRows = config.path("maxRows").isNumber()
                    ? config.path("maxRows").asInt() : defaults.maxRows();
            int timeoutMs = request != null && request.timeoutMs() > 0 ? request.timeoutMs() : configTimeout;
            int maxRows = request != null && request.maxRows() > 0 ? request.maxRows() : configMaxRows;
            String demoMode = config.path("demoMode").asText("live").trim().toLowerCase(Locale.ROOT);
            String username = config.path("username").asText("");
            String password = resolvePasswordRef(config.path("passwordRef").asText(""));
            return new Settings(url, username, password,
                    timeoutMs > 0 ? timeoutMs : 60_000,
                    maxRows > 0 ? maxRows : 10_000,
                    demoMode.isBlank() ? "live" : demoMode);
        }
    }

    @FunctionalInterface
    interface ConnectionOpener {
        Connection open(Settings settings) throws SQLException;
    }
}

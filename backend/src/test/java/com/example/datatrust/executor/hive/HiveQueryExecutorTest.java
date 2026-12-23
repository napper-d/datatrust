package com.example.datatrust.executor.hive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.config.EnvPlaceholders;
import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.fixture.FixtureQueryExecutor;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.example.datatrust.executor.spi.QueryRequest;
import com.example.datatrust.executor.spi.QueryResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.env.MockEnvironment;

/**
 * Hive 执行器：JDBC 结果映射、行数截断、证据来源、只读保护、超时、fixture 模式。
 * 不连真实 Hive；JDBC 连接用 Mockito 替身。
 */
class HiveQueryExecutorTest {

    private final ObjectMapper json = new ObjectMapper();
    private final ExecutorProperties defaults = new ExecutorProperties(60_000, 10_000);

    private EngineProfileRepository engines;
    private EngineProfile profile;
    private FixtureQueryExecutor fixtures;

    @BeforeEach
    void setUp() {
        engines = mock(EngineProfileRepository.class);
        profile = new EngineProfile();
        profile.setName("hive");
        profile.setType("HIVE");
        profile.setLanguage("SQL");
        profile.setConfig("""
                {"url":"jdbc:hive2://localhost:10000/movie_dw","username":"spark",
                 "passwordRef":"${HIVE_PASSWORD:}","timeoutMs":180000,"maxRows":10000,"demoMode":"live"}
                """);
        when(engines.findByName("hive")).thenReturn(Optional.of(profile));
        fixtures = mock(FixtureQueryExecutor.class);
    }

    private HiveQueryExecutor executor(HiveQueryExecutor.ConnectionOpener opener) {
        return new HiveQueryExecutor(engines, json, defaults, fixtures, opener,
                new EnvPlaceholders(new MockEnvironment()));
    }

    private static QueryRequest request(String sql, int maxRows, int timeoutMs) {
        return new QueryRequest("B01", "hive", "SQL", sql,
                Map.of("year_from", 1900, "year_to", 2030), timeoutMs, maxRows);
    }

    @Test
    void draftRejectsAnalysisErrorsReturnedAsRows() throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        ResultSet result = mock(ResultSet.class);
        ResultSetMetaData meta = mock(ResultSetMetaData.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(result);
        when(result.getMetaData()).thenReturn(meta);
        when(meta.getColumnCount()).thenReturn(1);
        when(meta.getColumnLabel(1)).thenReturn("plan");
        when(result.next()).thenReturn(true, false);
        when(result.getObject(1)).thenReturn("Error occurred during query planning");
        String sql = "SELECT count(*) AS n FROM movie_dw.entity e LIMIT 1";
        assertThatThrownBy(() -> executor(settings -> connection).explain(request(sql,128,15000)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(statement).executeQuery("EXPLAIN "+sql);
        verify(statement, never()).executeQuery(sql);
        verifyNoInteractions(fixtures);
    }

    @Test
    void executesSqlOnHiveAndMapsJdbcValuesToLiveEvidence() throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        ResultSet resultSet = mock(ResultSet.class);
        ResultSetMetaData meta = mock(ResultSetMetaData.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(resultSet);
        when(resultSet.getMetaData()).thenReturn(meta);
        when(meta.getColumnCount()).thenReturn(2);
        when(meta.getColumnLabel(1)).thenReturn("year");
        when(meta.getColumnLabel(2)).thenReturn("entity_count");
        when(resultSet.next()).thenReturn(true, true, false);
        when(resultSet.getObject(1)).thenReturn(1900, 1901);
        when(resultSet.getObject(2)).thenReturn(5L, 6L);

        QueryResult result = executor(settings -> connection).execute(
                request("SELECT year, entity_count FROM movie_dw.entity WHERE year BETWEEN {year_from} AND {year_to}",
                        10, 0));

        assertThat(result.columns()).containsExactly("year", "entity_count");
        assertThat(result.rows()).hasSize(2);
        assertThat(result.rows().get(0)).containsExactly(1900, 5L);
        assertThat(result.rows().get(1)).containsExactly(1901, 6L);
        assertThat(result.truncated()).isFalse();
        assertThat(result.evidenceSource()).isEqualTo("LIVE");
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(statement).executeQuery(sql.capture());
        assertThat(sql.getValue()).contains("BETWEEN 1900 AND 2030").doesNotContain("{year_from}");
    }

    @Test
    void readsAtMostMaxRowsAndSetsTruncatedWhenMoreRowsExist() throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        ResultSet resultSet = mock(ResultSet.class);
        ResultSetMetaData meta = mock(ResultSetMetaData.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(resultSet);
        when(resultSet.getMetaData()).thenReturn(meta);
        when(meta.getColumnCount()).thenReturn(1);
        when(meta.getColumnLabel(1)).thenReturn("year");
        when(resultSet.next()).thenReturn(true, true, true);
        when(resultSet.getObject(1)).thenReturn(1900, 1901);

        QueryResult result = executor(settings -> connection)
                .execute(request("SELECT year FROM movie_dw.entity", 2, 0));

        assertThat(result.rows()).hasSize(2);
        assertThat(result.truncated()).isTrue();
        assertThat(result.evidenceSource()).isEqualTo("LIVE");
    }

    @Test
    void readOnlyGuardRejectsDmlBeforeAnyConnectionIsOpened() {
        HiveQueryExecutor.ConnectionOpener opener = mock(HiveQueryExecutor.ConnectionOpener.class);
        HiveQueryExecutor executor = executor(opener);

        assertThatThrownBy(() -> executor.execute(request("DROP TABLE movie_dw.review", 10, 0)))
                .isInstanceOf(QueryExecutionException.class)
                .hasMessageContaining("只读");
        verifyNoInteractions(opener);
        verifyNoInteractions(fixtures);
    }

    @Test
    void wrapsSqlExceptionsInQueryExecutionException() throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenThrow(new SQLException("table not found: review"));

        assertThatThrownBy(() -> executor(settings -> connection)
                .execute(request("SELECT * FROM movie_dw.review", 10, 0)))
                .isInstanceOf(QueryExecutionException.class)
                .hasMessageContaining("Hive 查询失败")
                .hasMessageContaining("table not found");
    }

    @Test
    void cancelsTheStatementAndReportsTimeoutWhenTheTimeoutFires() throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        CountDownLatch cancelled = new CountDownLatch(1);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenAnswer(invocation -> {
            if (!cancelled.await(2, TimeUnit.SECONDS)) {
                throw new SQLException("cancel was never called");
            }
            throw new SQLException("Query cancelled by cancel()");
        });
        doAnswer(invocation -> {
            cancelled.countDown();
            return null;
        }).when(statement).cancel();

        assertThatThrownBy(() -> executor(settings -> connection)
                .execute(request("SELECT * FROM movie_dw.review", 10, 80)))
                .isInstanceOf(QueryExecutionException.class)
                .hasMessageContaining("超时");
        verify(statement).cancel();
    }

    @Test
    void fixtureDemoModeDelegatesToFixtureReplayWithoutTouchingHive() {
        profile.setConfig("""
                {"url":"jdbc:hive2://localhost:10000/movie_dw","timeoutMs":180000,"maxRows":10000,"demoMode":"fixture"}
                """);
        QueryRequest request = request("SELECT 1", 10, 0);
        QueryResult recorded = new QueryResult(List.of("year"), List.of(List.of(1900)), 12L, false, "RECORDED");
        when(fixtures.execute(request)).thenReturn(recorded);
        HiveQueryExecutor.ConnectionOpener opener = mock(HiveQueryExecutor.ConnectionOpener.class);

        QueryResult result = executor(opener).execute(request);

        assertThat(result).isSameAs(recorded);
        assertThat(result.evidenceSource()).isEqualTo("RECORDED");
        verify(fixtures).execute(request);
        verifyNoInteractions(opener);
    }

    @Test
    void passwordRefResolvesEnvironmentDefaultsWithoutLeakingIntoTheCallSite() {
        var placeholders = new EnvPlaceholders(new MockEnvironment());
        assertThat(placeholders.resolve("${HIVE_PASSWORD_NOT_SET_ANYWHERE:}")).isEmpty();
        assertThat(placeholders.resolve("${HIVE_PASSWORD_NOT_SET_ANYWHERE:fallback}"))
                .isEqualTo("fallback");
        assertThat(placeholders.resolve("plain-secret")).isEqualTo("plain-secret");
    }
}

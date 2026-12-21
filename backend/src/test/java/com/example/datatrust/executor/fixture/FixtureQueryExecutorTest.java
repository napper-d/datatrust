package com.example.datatrust.executor.fixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.datatrust.config.PackLocator;
import com.example.datatrust.config.PackProperties;
import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.example.datatrust.executor.spi.QueryLanguage;
import com.example.datatrust.executor.spi.QueryRequest;
import com.example.datatrust.executor.spi.QueryResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FixtureQueryExecutorTest {

    @TempDir
    Path root;

    private final ObjectMapper json = new ObjectMapper();
    private FixtureQueryExecutor executor;

    @BeforeEach
    void setUp() throws IOException {
        Path pack = root.resolve("movie-dw");
        Files.createDirectories(pack.resolve("fixtures/recorded"));
        Files.writeString(pack.resolve("suite.yaml"), "suite:\n  id: movie-dw\n");
        executor = new FixtureQueryExecutor(new PackLocator(new PackProperties(root.toString())), json);
    }

    private static QueryRequest hiveRequest(String sql) {
        return new QueryRequest("B01", EngineType.HIVE, QueryLanguage.SQL, sql, Map.of(), 60_000, 10_000);
    }

    private void writeFixture(String caseId, String sql, String source, String queryHash, String rowsJson) throws IOException {
        Path file = root.resolve("movie-dw/fixtures/recorded/" + caseId + "-hive.json");
        String content = """
                {
                  "caseId": "%s",
                  "engine": "hive",
                  "recordedAt": "2026-12-17T08:00:00Z",
                  "engineVersion": "Spark 3.5.10",
                  "queryHash": "%s",
                  "recordedBy": "M3",
                  "columns": ["year", "entity_count"],
                  "rows": %s,
                  "elapsedMs": 613,
                  "truncated": false,
                  "source": "%s"
                }
                """.formatted(caseId, queryHash, rowsJson, source);
        Files.writeString(file, content);
    }

    @Test
    void replaysARecordedFixtureAsRecordedEvidence() throws IOException {
        String sql = "SELECT year, COUNT(*) AS entity_count FROM movie_dw.entity WHERE year >= 1900 GROUP BY year\n";
        writeFixture("B01", sql, "recorded", FixtureQueryExecutor.queryHash(sql), "[[1900, 1], [1901, 2]]");

        QueryResult result = executor.execute(hiveRequest(sql));

        assertThat(result.columns()).containsExactly("year", "entity_count");
        assertThat(result.rows()).hasSize(2);
        assertThat(result.rows().get(0)).containsExactly(1900, 1);
        assertThat(result.elapsedMs()).isEqualTo(613L);
        assertThat(result.truncated()).isFalse();
        assertThat(result.evidenceSource()).isEqualTo("RECORDED");
    }

    @Test
    void queryHashIsCrlfInsensitive() throws IOException {
        String sql = "SELECT 1\n" + "FROM t\n";
        writeFixture("B01", sql, "recorded", FixtureQueryExecutor.queryHash(sql), "[[1900, 1]]");

        QueryResult result = executor.execute(hiveRequest("SELECT 1\r\nFROM t\r\n"));

        assertThat(result.evidenceSource()).isEqualTo("RECORDED");
    }

    @Test
    void missingRecordedFixtureIsNotAnExecutionError() {
        assertThatThrownBy(() -> executor.execute(hiveRequest("SELECT 1")))
                .isInstanceOf(FixtureMissingException.class)
                .hasMessageContaining("B01-hive.json");
    }

    @Test
    void aDevFixtureInTheRecordedFolderIsRejected() throws IOException {
        String sql = "SELECT 1";
        writeFixture("B01", sql, "dev", FixtureQueryExecutor.queryHash(sql), "[[1900, 1]]");

        assertThatThrownBy(() -> executor.execute(hiveRequest(sql)))
                .isInstanceOf(QueryExecutionException.class)
                .hasMessageContaining("source 必须是 recorded");
    }

    @Test
    void aStaleQueryHashIsRejectedInsteadOfBeingSilentlyReplayed() throws IOException {
        String oldSql = "SELECT 1";
        writeFixture("B01", oldSql, "recorded", FixtureQueryExecutor.queryHash(oldSql), "[[1900, 1]]");

        assertThatThrownBy(() -> executor.execute(hiveRequest("SELECT 2")))
                .isInstanceOf(QueryExecutionException.class)
                .hasMessageContaining("queryHash 过期");
    }

    @Test
    void malformedRecordedMetadataIsRejected() throws IOException {
        String sql = "SELECT 1";
        writeFixture("B01", sql, "recorded", "", "[[1900, 1]]");

        assertThatThrownBy(() -> executor.execute(hiveRequest(sql)))
                .isInstanceOf(QueryExecutionException.class)
                .hasMessageContaining("缺少 recordedAt / engineVersion / queryHash");
    }
}

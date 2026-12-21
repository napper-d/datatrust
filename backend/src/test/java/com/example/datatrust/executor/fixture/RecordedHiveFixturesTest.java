package com.example.datatrust.executor.fixture;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.datatrust.compare.ValueEquality;
import com.example.datatrust.config.PackLocator;
import com.example.datatrust.config.PackProperties;
import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.executor.spi.QueryLanguage;
import com.example.datatrust.executor.spi.QueryRequest;
import com.example.datatrust.executor.spi.QueryResult;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 用仓库里真实的 recorded fixtures 做一次回放冒烟：
 * 10 条 DataTrust Hive SQL 的 queryHash 必须与 fixture 中记录的一致，
 * 回放的列 / 行与 golden 按统一容差相等，证据来源必须是 RECORDED。
 */
class RecordedHiveFixturesTest {

    private static final List<String> CASES =
            List.of("B01", "B02", "B03", "B04", "B05", "B06", "B07", "B08", "B09", "B11");

    @Test
    void allTenRealSparkRecordingsReplayAndMatchGoldenWithinTolerance() throws Exception {
        Path pack = Path.of("../packs/movie-dw").toAbsolutePath().normalize();
        ObjectMapper json = new ObjectMapper();
        FixtureQueryExecutor executor = new FixtureQueryExecutor(
                new PackLocator(new PackProperties(pack.getParent().toString())), json);

        for (String caseId : CASES) {
            String sql = Files.readString(pack.resolve("queries/hive/" + caseId + ".sql"));
            QueryRequest request = new QueryRequest(
                    caseId, EngineType.HIVE, QueryLanguage.SQL, sql, Map.of(), 180_000, 10_000);

            QueryResult result = executor.execute(request);

            JsonNode golden = json.readTree(pack.resolve("golden/" + caseId + ".json").toFile());
            List<String> columns = json.convertValue(
                    golden.path("columns"), new TypeReference<List<String>>() { });
            List<List<Object>> rows = json.convertValue(
                    golden.path("rows"), new TypeReference<List<List<Object>>>() { });

            assertThat(result.evidenceSource()).as(caseId + " evidence").isEqualTo("RECORDED");
            assertThat(result.columns()).as(caseId + " columns").containsExactlyElementsOf(columns);
            assertThat(result.rows()).as(caseId + " row count").hasSize(rows.size());
            for (int r = 0; r < rows.size(); r++) {
                for (int c = 0; c < columns.size(); c++) {
                    boolean equal = ValueEquality.equal(result.rows().get(r).get(c), rows.get(r).get(c), 1e-6);
                    if (!equal) {
                        throw new AssertionError(caseId + " mismatch at row " + r + " column " + columns.get(c)
                                + ": actual=" + result.rows().get(r).get(c) + " golden=" + rows.get(r).get(c));
                    }
                }
            }
        }
    }
}

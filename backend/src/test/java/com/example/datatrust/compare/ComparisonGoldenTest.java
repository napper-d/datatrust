package com.example.datatrust.compare;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.datatrust.suite.GoldenCase;
import com.example.datatrust.suite.SuiteYamlParser;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** 在内存中改动标准答案副本，检查每种真实列结构。无需任何数据库。 */
class ComparisonGoldenTest {
    private final Path pack = Path.of("../packs/movie-dw");
    private final ObjectMapper json = new ObjectMapper();
    private final ComparisonEngineImpl engine = new ComparisonEngineImpl();

    @TestFactory
    List<DynamicTest> replayMovieCases() {
        var suite = new SuiteYamlParser().parse(pack.resolve("suite.yaml"));
        List<DynamicTest> tests = new ArrayList<>();
        for (var query : suite.cases()) {
            var files = new ArrayList<>(query.goldenVariants().values());
            files.add(query.golden());
            for (String file : files) {
                tests.add(DynamicTest.dynamicTest(file, () -> replay(file, query.key())));
            }
        }
        return tests;
    }

    private void replay(String file, List<String> keys) throws IOException {
        var golden = json.readValue(pack.resolve(file).toFile(), GoldenCase.class);
        var rows = golden.rows();
        var columns = golden.columns();
        var reversed = new ComparisonInput(golden.caseId(), columns, rows, rows.reversed(), null);
        assertThat(engine.compare(reversed, keys).pass()).as(file).isTrue();

        if (!rows.isEmpty()) {
            var actual = new ArrayList<>(rows);
            var changed = new ArrayList<>(rows.getFirst());
            String measure = columns.stream().filter(c -> !keys.contains(c)).findFirst().orElseThrow();
            changed.set(columns.indexOf(measure), "__test_change__");
            actual.set(0, changed);
            var input = new ComparisonInput(golden.caseId(), columns, rows, actual, null);
            var result = engine.compare(input, keys);
            assertThat(result.pass()).isFalse();
            assertThat(result.diff().mismatched()).extracting(FieldDiff::column).containsExactly(measure);
        }
    }
}

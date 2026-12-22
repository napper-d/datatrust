package com.example.datatrust.suite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * {@code suite.yaml} 解析与校验。纯单元测试，不启动 Spring、不连数据库。
 */
class SuiteYamlParserTest {

    private final SuiteYamlParser parser = new SuiteYamlParser();

    @Test
    void parsesTheMovieDwPack() {
        SuiteDefinition definition = parser.parse(Path.of("../packs/movie-dw/suite.yaml"));

        assertThat(definition.id()).isEqualTo("movie-dw");
        assertThat(definition.dataset()).isEqualTo("movie_dw");
        assertThat(definition.version()).isEqualTo("20261202");
        assertThat(definition.cases()).hasSize(17);
        assertThat(definition.implementationCount()).isEqualTo(33);
        assertThat(definition.defaults().tolerance()).isEqualTo(1e-6);
        assertThat(definition.defaults().severity()).isEqualTo("HIGH");
        assertThat(definition.defaults().timeoutMs()).isEqualTo(60_000);
        assertThat(definition.defaults().maxRows()).isEqualTo(10_000);
    }

    @Test
    void keepsEngineSpecificImplementations() {
        SuiteDefinition definition = parser.parse(Path.of("../packs/movie-dw/suite.yaml"));

        SuiteDefinition.CaseDef b03 = caseOf(definition, "B03");
        assertThat(b03.implementations()).extracting(SuiteDefinition.Implementation::engine)
                .containsExactly("hive");
        assertThat(b03.goldenVariants()).containsKey("quarter");

        SuiteDefinition.CaseDef b05 = caseOf(definition, "B05");
        assertThat(b05.implementations()).extracting(SuiteDefinition.Implementation::engine)
                .containsExactly("postgres", "hive", "neo4j");
        assertThat(b05.params()).containsEntry("keyword", "Harry");
        assertThat(b05.output()).containsExactly(
                "entity_id", "display_title", "year", "version_count", "product_count", "review_count");
        assertThat(b05.key()).containsExactly("entity_id");
        assertThat(b05.tables()).containsExactly("entity", "entity_product", "review");
        assertThat(definition.cases()).allSatisfy(c -> assertThat(c.tables()).isNotEmpty());
    }

    @Test
    void acceptsArbitraryEngineNamesAndOptionalLanguage() {
        String yaml = """
                suite:
                  id: demo
                  dataset: demo_dw
                  version: "1"
                  cases:
                    - queryId: Q1
                      tables: [orders]
                      output: [a]
                      key: [a]
                      golden: golden/Q1.json
                      implementations:
                        - { engine: mysql, file: queries/mysql/Q1.sql }
                        - { engine: trino-2, language: sql, file: queries/trino/Q1.sql }
                """;

        SuiteDefinition definition = parser.parse(yaml);

        SuiteDefinition.CaseDef q1 = caseOf(definition, "Q1");
        assertThat(q1.implementations()).extracting(SuiteDefinition.Implementation::engine)
                .containsExactly("mysql", "trino-2");
        assertThat(q1.implementations().get(0).language()).isNull();
        assertThat(q1.implementations().get(1).language()).isEqualTo("SQL");
        assertThat(q1.tables()).containsExactly("orders");
    }

    @Test
    void keepsCompositeKeysAndAllowsAnEmptyKeyForSingleRowCases() {
        SuiteDefinition definition = parser.parse(Path.of("../packs/movie-dw/suite.yaml"));

        assertThat(caseOf(definition, "B10").key()).containsExactly("director_id", "actor_id");
        assertThat(caseOf(definition, "B14").key()).isEmpty();
        assertThat(definition.cases()).allSatisfy(c ->
                assertThat(c.key()).allSatisfy(column -> assertThat(c.output()).contains(column)));
    }

    @Test
    void rejectsDuplicateQueryIds() {
        String yaml = """
                suite:
                  id: demo
                  dataset: demo_dw
                  version: "1"
                  cases:
                    - queryId: B01
                      output: [a]
                      key: [a]
                      golden: golden/B01.json
                      implementations:
                        - { engine: postgres, language: SQL, file: queries/postgres/B01.sql }
                    - queryId: B01
                      output: [a]
                      key: [a]
                      golden: golden/B01.json
                      implementations:
                        - { engine: postgres, language: SQL, file: queries/postgres/B01.sql }
                """;

        assertThatThrownBy(() -> parser.parse(yaml))
                .isInstanceOf(InvalidSuiteException.class)
                .hasMessageContaining("重复定义");
    }

    @Test
    void collectsEveryProblemInsteadOfFailingFast() {
        String yaml = """
                suite:
                  id: demo
                  dataset: demo_dw
                  version: "1"
                  cases:
                    - queryId: B01
                      tier: nightly
                      output: []
                      implementations:
                        - { engine: "bad engine", language: SQL, file: x.sql }
                """;

        assertThatThrownBy(() -> parser.parse(yaml))
                .isInstanceOfSatisfying(InvalidSuiteException.class, ex -> {
                    assertThat(ex.getProblems())
                            .anyMatch(p -> p.contains("tier"))
                            .anyMatch(p -> p.contains("output"))
                            .anyMatch(p -> p.contains("key"))
                            .anyMatch(p -> p.contains("golden"))
                            .anyMatch(p -> p.contains("engine"));
                });
    }

    @Test
    void rejectsMalformedYaml() {
        assertThatThrownBy(() -> parser.parse("suite: [unclosed"))
                .isInstanceOf(InvalidSuiteException.class)
                .hasMessageContaining("YAML");
    }

    private static SuiteDefinition.CaseDef caseOf(SuiteDefinition definition, String queryId) {
        return definition.cases().stream()
                .filter(c -> c.queryId().equals(queryId))
                .findFirst()
                .orElseThrow();
    }
}

package com.example.datatrust.suite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.datatrust.testsupport.PackFacts;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * {@code suite.yaml} 解析与校验。纯单元测试，不启动 Spring、不连数据库。
 * 期望值来自 {@link PackFacts} 对原始 YAML 的独立读取，不写死 pack 当前计数。
 */
class SuiteYamlParserTest {

    private final SuiteYamlParser parser = new SuiteYamlParser();
    private final PackFacts facts = PackFacts.movieDw();

    @Test
    void parsesTheMovieDwPack() {
        SuiteDefinition definition = parser.parse(Path.of("../packs/movie-dw/suite.yaml"));

        assertThat(definition.id()).isEqualTo(facts.id());
        assertThat(definition.dataset()).isEqualTo(facts.dataset());
        assertThat(definition.version()).isEqualTo(facts.version());
        assertThat(definition.cases()).hasSize(facts.caseCount());
        assertThat(definition.implementationCount()).isEqualTo(facts.implementationCount());
        assertThat(definition.defaults().tolerance()).isEqualTo(facts.defaultTolerance());
        assertThat(definition.defaults().severity()).isEqualTo(facts.defaultSeverity());
        assertThat(definition.defaults().timeoutMs()).isEqualTo(facts.defaultTimeoutMs());
        assertThat(definition.defaults().maxRows()).isEqualTo(facts.defaultMaxRows());
    }

    @Test
    void keepsEngineSpecificImplementations() {
        SuiteDefinition definition = parser.parse(Path.of("../packs/movie-dw/suite.yaml"));

        SuiteDefinition.CaseDef b03 = caseOf(definition, "B03");
        assertThat(b03.implementations()).extracting(SuiteDefinition.Implementation::engine)
                .containsExactlyElementsOf(facts.enginesOf("B03"));
        assertThat(b03.goldenVariants().keySet())
                .containsExactlyInAnyOrderElementsOf(facts.goldenVariantKeys("B03"));

        SuiteDefinition.CaseDef b05 = caseOf(definition, "B05");
        assertThat(b05.implementations()).extracting(SuiteDefinition.Implementation::engine)
                .containsExactlyElementsOf(facts.enginesOf("B05"));
        assertThat(b05.params()).containsEntry("keyword", facts.param("B05", "keyword").asText());
        assertThat(b05.output()).containsExactlyElementsOf(facts.outputOf("B05"));
        assertThat(b05.key()).containsExactlyElementsOf(facts.keyOf("B05"));
        assertThat(b05.tables()).containsExactlyElementsOf(facts.tablesOf("B05"));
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

        assertThat(caseOf(definition, "B10").key()).containsExactlyElementsOf(facts.keyOf("B10"));
        assertThat(facts.keyOf("B10")).hasSizeGreaterThan(1);
        assertThat(caseOf(definition, "B14").key()).isEmpty();
        assertThat(facts.keyOf("B14")).isEmpty();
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

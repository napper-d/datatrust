package com.example.datatrust.assertion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.datatrust.config.PackLocator;
import com.example.datatrust.config.PackProperties;
import com.example.datatrust.testsupport.PackFacts;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RulePackLoaderTest {

    private final RulePackLoader loader =
            new RulePackLoader(new PackLocator(new PackProperties("../packs")));
    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());
    private final PackFacts facts = PackFacts.movieDw();

    @Test
    void loadsEveryRuleDeclaredInThePack() {
        var rules = loader.load("movie-dw");
        assertThat(rules).hasSize(facts.ruleCount());
        assertThat(rules).extracting(Rule::id).containsExactlyElementsOf(facts.ruleIds());
        var counts = rules.stream().collect(Collectors.groupingBy(Rule::type, Collectors.counting()));
        for (RuleType type : RuleType.values()) {
            assertThat(counts.getOrDefault(type, 0L)).as("type %s", type)
                    .isEqualTo(facts.ruleTypeCounts().getOrDefault(type.name(), 0L));
        }
        assertThat(java.util.Arrays.stream(RuleType.values()).map(Enum::name).toList())
                .containsAll(facts.ruleTypeCounts().keySet());
        assertThat(rules).allSatisfy(rule ->
                assertThat(rule.severity()).isIn("CRITICAL", "HIGH", "MEDIUM", "LOW"));
        assertThat(rules).filteredOn(rule -> rule.type() == RuleType.UNIQUENESS)
                .allSatisfy(rule -> assertThat(rule.severity()).isEqualTo("CRITICAL"));
    }

    @Test
    void preservesCompositeKeysThresholdsAndEnumerations() {
        var byId = loader.load("movie-dw").stream()
                .collect(Collectors.toMap(Rule::id, Function.identity()));
        assertThat(byId.get("PK_product_genre").params().columns()).containsExactly("asin", "genre_id", "source");
        assertThat(byId.get("PK_entity_genre").params().columns()).containsExactly("entity_id", "genre_id", "source");
        assertThat(byId.get("PK_person_alias").params().columns()).containsExactly("person_id", "raw_name");
        assertThat(byId.get("PK_entity_person").params().columns()).containsExactly("entity_id", "person_id", "role");
        assertThat(byId.get("PK_entity_product_asin").params().columns()).containsExactly("asin");

        assertThat(byId.get("null_entity_year").params().maxRate()).isEqualByComparingTo(new BigDecimal("0.65"));
        assertThat(byId.get("null_review_rating").params().maxRate()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(byId.get("rating_range").params().min()).isEqualTo(1);
        assertThat(byId.get("rating_range").params().max()).isEqualTo(5);
        assertThat(byId.get("role_enum").params().allowed()).containsExactlyInAnyOrder("actor", "director");
        assertThat(byId.get("v8_class_enum").params().allowed()).containsExactlyInAnyOrder(
                "movie", "not_applicable", "non_movie", "series", "concert_or_other", "collection", "uncertain");
        assertThat(byId.get("FK_review_asin").params().parentTable()).isEqualTo("product");
        assertThat(byId.get("FK_review_asin").params().childColumns()).containsExactly("asin");
        assertThat(byId.get("FK_review_asin").params().parentColumns()).containsExactly("asin");
    }

    @Test
    void missingRulesFileMeansNoAssertions(@TempDir Path root) throws Exception {
        Files.createDirectories(root.resolve("empty-pack"));
        Files.writeString(root.resolve("empty-pack/suite.yaml"), "suite: {id: empty}\n");
        var local = new RulePackLoader(new PackLocator(new PackProperties(root.toString())));
        assertThat(local.load("empty-pack")).isEmpty();
    }

    @Test
    void rejectsInvalidRulesWithClearMessages() {
        assertThatThrownBy(() -> parse("""
                rules:
                  - id: bad_name
                    type: UNIQUENESS
                    target: product
                    params: { columns: ["asin; DROP TABLE product"] }
                    severity: CRITICAL
                """)).hasMessageContaining("非法表名或列名");
        assertThatThrownBy(() -> parse("""
                rules:
                  - id: dup
                    type: NULL_RATE
                    target: review.rating
                    params: { maxRate: 0.0 }
                    severity: HIGH
                  - id: dup
                    type: NULL_RATE
                    target: review.rating
                    params: { maxRate: 0.0 }
                    severity: HIGH
                """)).hasMessageContaining("重复规则 id");
        assertThatThrownBy(() -> parse("""
                rules:
                  - id: x
                    type: NULL_RATE
                    target: review.rating
                    params: { maxRate: 0.0 }
                    severity: URGENT
                """)).hasMessageContaining("severity");
        assertThatThrownBy(() -> parse("""
                rules:
                  - id: x
                    type: NULL_RATE
                    target: review
                    params: { maxRate: 0.0 }
                    severity: HIGH
                """)).hasMessageContaining("table.column");
        assertThatThrownBy(() -> parse("""
                rules:
                  - id: x
                    type: NULL_RATE
                    target: review.rating
                    params: { maxRate: 1.2 }
                    severity: HIGH
                """)).hasMessageContaining("maxRate");
        assertThatThrownBy(() -> parse("""
                rules:
                  - id: x
                    type: VALUE_RANGE
                    target: review.rating
                    params: { min: 1 }
                    severity: HIGH
                """)).hasMessageContaining("min/max");
        assertThatThrownBy(() -> parse("""
                rules:
                  - id: x
                    type: VALUE_RANGE
                    target: review.rating
                    params: { min: 1, max: 5, allowed: [a] }
                    severity: HIGH
                """)).hasMessageContaining("只能提供");
        assertThatThrownBy(() -> parse("""
                rules:
                  - id: x
                    type: FOREIGN_KEY
                    target: review
                    params: { childColumns: [asin], parentTable: product, parentColumns: [asin, id] }
                    severity: HIGH
                """)).hasMessageContaining("数量必须一致");
        assertThatThrownBy(() -> parse("""
                rules:
                  - id: x
                    type: UNIQUENESS
                    target: product.asin
                    params: { columns: [asin] }
                    severity: CRITICAL
                """)).hasMessageContaining("必须是表名");
        assertThatThrownBy(() -> parse("""
                rules:
                  - id: x
                    type: NO_SUCH_TYPE
                    target: product
                    params: { columns: [asin] }
                    severity: CRITICAL
                """)).isInstanceOf(IllegalArgumentException.class);
    }

    private void parse(String content) throws Exception {
        loader.parse(yaml.readTree(content));
    }
}

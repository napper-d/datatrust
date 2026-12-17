package com.example.datatrust.executor.postgres;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.compare.ComparisonEngineImpl;
import com.example.datatrust.compare.ComparisonInput;
import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.executor.spi.QueryLanguage;
import com.example.datatrust.executor.spi.QueryRequest;
import com.example.datatrust.executor.spi.TableSchema;
import com.example.datatrust.suite.GoldenCase;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.StandardEnvironment;

/** 手动运行 -Dtest=PostgresSampleIT。只读连接现有抽样库，不创建或装载任何表。 */
class PostgresSampleIT {
    @Test
    void compareExistingSampleWithB01() throws Exception {
        var pack = Path.of("../packs/movie-dw");
        var config = new ObjectMapper(new YAMLFactory()).readTree(pack.resolve("engines/postgres.yaml").toFile())
                .required("engine");
        var profile = new EngineProfile();
        var json = new ObjectMapper();
        profile.setConfig(json.writeValueAsString(Map.of("url", config.required("url").asText(),
                "username", config.required("username").asText(), "passwordRef", config.required("password").asText())));
        var profiles = mock(EngineProfileRepository.class);
        when(profiles.findByName("postgres")).thenReturn(Optional.of(profile));
        var defaults = new ExecutorProperties(60000, 10000);
        var connections = new PostgresConnections(profiles, json, new StandardEnvironment(), defaults);
        try {
            var tables = new PostgresSchemaIntrospector(connections).introspect();
            var names = tables.stream().map(TableSchema::name).toList();
            assertThat(names).containsExactlyInAnyOrder("entity", "entity_genre", "entity_person",
                    "entity_product", "entity_review_score", "genre_dim", "genre_entity_count",
                    "movie_review_year", "person", "person_alias", "product", "product_genre", "review");
            assertThat(tables).allMatch(table -> !table.primaryKey().isEmpty());
            var executor = new PostgresQueryExecutor(connections, defaults);
            var target = executor.execute(new QueryRequest("schema", EngineType.POSTGRES, QueryLanguage.SQL,
                    "SELECT current_database(), current_schema()", Map.of(), 0, 0));
            assertThat(target.rows()).isEqualTo(List.of(List.of("movie_dw_sample", "public")));
            var golden = json.readValue(pack.resolve("golden/B01.json").toFile(), GoldenCase.class);
            String sql = """
                    SELECT year, count(*) AS entity_count
                    FROM public.entity
                    WHERE year BETWEEN :year_from AND :year_to
                    GROUP BY year ORDER BY year
                    """;
            var result = executor.execute(new QueryRequest("B01", EngineType.POSTGRES, QueryLanguage.SQL,
                    sql, golden.params(), 0, 0));
            assertThat(result.truncated()).isFalse();
            assertThat(result.columns()).isEqualTo(golden.columns());
            var input = new ComparisonInput("B01", result.columns(), golden.rows(), result.rows(), null);
            var outcome = new ComparisonEngineImpl().compare(input, List.of("year"));
            assertThat(outcome.diff().isEmpty()).as("B01: %s", outcome.diff()).isTrue();
            System.out.printf("B01 PASS: movie_dw_sample.public.entity, %d tables, %d rows, %d ms, hash=%s%n",
                    tables.size(), result.rowCount(), result.elapsedMs(), outcome.resultHash());
        } finally {
            connections.close();
        }
    }
}

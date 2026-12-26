package com.example.datatrust.executor.neo4j;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.compare.ValueEquality;
import com.example.datatrust.suite.CasePlanner;
import com.example.datatrust.suite.QueryCaseRepository;
import com.example.datatrust.suite.SuiteImportService;
import com.example.datatrust.testsupport.PackFacts;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.Neo4jContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

/** Opt-in, isolated, full row-by-row comparison against the local ETL CSV export. */
@SpringBootTest
@Testcontainers
@EnabledIfEnvironmentVariable(named = "DATATRUST_NEO4J_CSV", matches = ".+")
class Neo4jSampleIT {

    private static final String IMPORT = """
            neo4j-admin dbms set-initial-password "${NEO4J_AUTH#*/}"
            neo4j-admin database import full neo4j --id-type=string --multiline-fields=true \
              --legacy-style-quoting=false --bad-tolerance=0 --threads=4 --max-off-heap-memory=512m \
              --report-file=/tmp/import.report --nodes=Entity=/sample/Entity.csv \
              --nodes=Product=/sample/Product.csv --nodes=Genre=/sample/Genre.csv \
              --nodes=Person=/sample/Person.csv --nodes=Reviewer=/sample/Reviewer.csv \
              --relationships=BELONGS_TO=/sample/BELONGS_TO.csv \
              --relationships=HAS_GENRE=/sample/HAS_GENRE.csv \
              --relationships=REVIEWED=/sample/REVIEWED.csv --relationships=/sample/credits.csv
            exec neo4j console
            """;

    @Container
    static final Neo4jContainer<?> GRAPH = sampleGraph();
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void databases(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired SuiteImportService suites;
    @Autowired QueryCaseRepository cases;
    @Autowired CasePlanner planner;
    @Autowired Neo4jQueryExecutor executor;
    @Autowired EngineProfileRepository engineProfiles;
    @Autowired ObjectMapper json;

    private static Neo4jContainer<?> sampleGraph() {
        var graph = new Neo4jContainer<>("neo4j:5.26-community").withRandomPassword()
                .withStartupTimeout(Duration.ofMinutes(3)).withCommand("bash", "-ec", IMPORT);
        Path csv = Path.of(System.getenv("DATATRUST_NEO4J_CSV"));
        for (String name : List.of("Entity", "Product", "Genre", "Person", "Reviewer",
                "BELONGS_TO", "HAS_GENRE", "REVIEWED", "credits")) {
            var file = csv.resolve(name + ".csv");
            if (!Files.isRegularFile(file)) throw new IllegalArgumentException("Missing " + file);
            graph.withCopyFileToContainer(MountableFile.forHostPath(file), "/sample/" + name + ".csv");
        }
        return graph;
    }

    @TestFactory
    List<DynamicTest> compareAllQueries() throws Exception {
        var profile = engineProfiles.findByName("neo4j").orElseThrow();
        profile.setConfig(json.writeValueAsString(Map.of(
                "uri", GRAPH.getBoltUrl(),
                "username", "neo4j",
                "passwordRef", GRAPH.getAdminPassword(),
                "dataset", "movie_dw")));
        engineProfiles.save(profile);
        var suite = suites.require(suites.importPack("movie-dw").suiteId());
        var tests = new ArrayList<DynamicTest>();
        for (var item : cases.findBySuiteIdOrderByQueryIdAsc(suite.getId())) {
            if (!planner.implementations(item).contains("neo4j")) continue;
            tests.add(dynamicTest(item.getQueryId(), () -> {
                var plan = planner.plan(suite, item, "neo4j");
                var golden = plan.golden();
                var actual = executor.execute(plan.request());
                assertThat(actual.columns()).containsExactlyElementsOf(golden.columns());
                assertThat(actual.truncated()).isFalse();
                assertThat(actual.rows()).hasSize(golden.actualRowCount());
                for (int i = 0; i < golden.actualRowCount(); i++) {
                    for (int j = 0; j < golden.columns().size(); j++) {
                        Object expected = golden.rows().get(i).get(j);
                        Object value = actual.rows().get(i).get(j);
                        assertThat(ValueEquality.equal(expected, value, plan.options().tolerance()))
                                .as("%s row %d %s: expected %s, got %s", item.getQueryId(), i,
                                        golden.columns().get(j), expected, value).isTrue();
                    }
                }
            }));
        }
        assertThat(tests).hasSize(PackFacts.movieDw().engineCount("neo4j"));
        return tests;
    }
}

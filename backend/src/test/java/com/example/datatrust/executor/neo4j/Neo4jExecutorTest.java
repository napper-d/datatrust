package com.example.datatrust.executor.neo4j;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.config.EnvPlaceholders;
import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.example.datatrust.executor.spi.QueryRequest;
import com.example.datatrust.suite.SuiteYamlParser;
import com.example.datatrust.testsupport.PackFacts;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.springframework.mock.env.MockEnvironment;
import org.testcontainers.containers.Neo4jContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
class Neo4jExecutorTest {
    @Container
    static final Neo4jContainer<?> GRAPH = new Neo4jContainer<>("neo4j:5.26-community").withRandomPassword();
    static final ExecutorProperties DEFAULTS = new ExecutorProperties(30000, 2);
    static Driver driver;
    static Neo4jConnections connections;
    static Neo4jQueryExecutor executor;
    static Neo4jSchemaIntrospector introspector;

    @BeforeAll
    static void seed() throws Exception {
        driver = GraphDatabase.driver(GRAPH.getBoltUrl(), AuthTokens.basic("neo4j", GRAPH.getAdminPassword()));
        var json = new ObjectMapper();
        var profile = new EngineProfile();
        profile.setName("neo4j");
        profile.setType("NEO4J");
        profile.setLanguage("CYPHER");
        profile.setEnabled(true);
        profile.setConfig(json.writeValueAsString(Map.of(
                "uri", GRAPH.getBoltUrl(),
                "username", "neo4j",
                "passwordRef", "${NEO4J_PASSWORD}")));
        var repo = mock(EngineProfileRepository.class);
        when(repo.findByName("neo4j")).thenReturn(Optional.of(profile));
        connections = new Neo4jConnections(repo, json,
                new EnvPlaceholders(new MockEnvironment().withProperty("NEO4J_PASSWORD", GRAPH.getAdminPassword())));
        executor = new Neo4jQueryExecutor(connections, DEFAULTS);
        introspector = new Neo4jSchemaIntrospector(connections, DEFAULTS, "neo4j");
        try (var session = driver.session()) {
            session.run("""
                    CREATE (:Person {name:'A', person_id:'p1'})-[:ACTED_IN {ordering:'2'}]->
                           (:Entity {entity_id:'e1', year:2008})
                    """).consume();
        }
    }

    @AfterAll
    static void close() {
        if (connections != null) connections.close();
        if (driver != null) driver.close();
    }

    private QueryRequest request(String body, int limit) {
        return new QueryRequest("test", "neo4j", "CYPHER", body, Map.of("n", 3), 0, limit);
    }

    @Test
    void usesDefaultsAndDistinguishesExactlyFullResultsFromTruncation() {
        String cypher = "UNWIND range(1,$n) AS i RETURN i, null AS missing ORDER BY i";
        var result = executor.execute(request(cypher, 0));
        assertThat(result.truncated()).isTrue();
        assertThat(result.columns()).containsExactly("i", "missing");
        assertThat(result.rows()).hasSize(2);
        assertThat(result.rows().get(1)).containsExactly(2L, null);
        assertThat(executor.execute(request(cypher, 3)).truncated()).isFalse();
    }

    @Test
    void rejectsWritesAndPreservesReadOnlyStringLiterals() {
        assertThatThrownBy(() -> executor.execute(request("/* read? */ CREATE (:Forbidden)", 1)))
                .isInstanceOf(QueryExecutionException.class).hasMessageContaining("case=test");
        var read = executor.execute(request("OPTIONAL MATCH (n:Forbidden) RETURN count(n), 'DELETE'", 1));
        assertThat(read.rows().getFirst()).containsExactly(0L, "DELETE");
        assertThatThrownBy(() -> executor.execute(request("MATCH (n) SET n.x = 3 RETURN n", 1)))
                .isInstanceOf(QueryExecutionException.class);
    }

    @Test
    void normalizesPathsAndNestedCollectionsWithoutDatabaseIds() {
        var result = executor.execute(request("""
                MATCH p=(m:Entity)<-[r:ACTED_IN]-(a:Person)
                RETURN a, r, p, {z: [2, null], a: ['B', 'A']} AS nested
                """, 1));
        var row = result.rows().getFirst();
        assertThat(row.get(0)).isEqualTo("{\"labels\":[\"Person\"],\"properties\":{\"name\":\"A\",\"person_id\":\"p1\"}}");
        assertThat(row.get(1)).isEqualTo("{\"properties\":{\"ordering\":\"2\"},\"type\":\"ACTED_IN\"}");
        assertThat(row.get(2).toString()).contains("\"forward\":false", "p1", "e1").doesNotContain("elementId");
        assertThat(row.get(3)).isEqualTo("{\"a\":[\"B\",\"A\"],\"z\":[2,null]}");
    }

    @Test
    void introspectsBothNodesAndRelationships() {
        var schema = introspector.introspect();
        assertThat(schema).extracting(t -> t.name()).contains("node:Person", "node:Entity", "rel:ACTED_IN");
        assertThat(schema.stream().filter(t -> t.name().equals("node:Entity")).findFirst().orElseThrow().columns())
                .extracting(c -> c.name()).containsExactly("entity_id", "year");
    }

    @Test
    void allDeclaredQueriesRunWithTheExactSuiteBindings() throws Exception {
        Path pack = Path.of("../packs/movie-dw");
        var suite = new SuiteYamlParser().parse(pack.resolve("suite.yaml"));
        int executed = 0;
        for (var item : suite.cases()) {
            for (var impl : item.implementations()) {
                if (!"neo4j".equals(impl.engine())) continue;
                var result = executor.execute(new QueryRequest(item.queryId(), "neo4j",
                        "CYPHER", Files.readString(pack.resolve(impl.file())), item.params(), 0, 0));
                assertThat(result.columns()).as(item.queryId()).containsExactlyElementsOf(item.output());
                assertThat(result.evidenceSource()).isEqualTo("LIVE");
                if (item.queryId().equals("B01")) assertThat(result.rows().getFirst()).containsExactly(2008L, 1L);
                executed++;
            }
        }
        assertThat(executed).isEqualTo(PackFacts.movieDw().engineCount("neo4j"));
    }
}

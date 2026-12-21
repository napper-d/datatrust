package com.example.datatrust.lineage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.datatrust.gate.AcceptanceService;
import com.example.datatrust.suite.SuiteImportService;
import jakarta.persistence.EntityManager;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Testcontainers(disabledWithoutDocker = true)
class LineageServiceTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired SuiteImportService suites;
    @Autowired JdbcClient jdbc;
    @Autowired AcceptanceService acceptance;
    @Autowired LineageService lineage;
    @Autowired MockMvc mvc;
    @Autowired EntityManager entities;

    @Test
    void historicalFindingKeepsItsOwnGateAfterPassingRerun() throws Exception {
        long suite = suites.importPack("movie-dw").suiteId();
        entities.flush();
        long first = insertRun(suite);
        long failed = insertResult(suite, first, "FAIL");
        acceptance.onRunFinished(first);
        entities.flush();
        long issue = jdbc.sql("select id from issue where result_id = ?").param(failed).query(Long.class).single();
        long second = insertRun(suite);
        long passed = insertResult(suite, second, "PASS");
        acceptance.onRunFinished(second);
        entities.flush();

        assertThat(lineage.coverage(suite).cells().get("B05").get("neo4j"))
                .isEqualTo(new CoverageCell(true, "PASS", passed));
        assertThat(lineage.impact("impl:B05:neo4j", 6).nodes()).extracting(LineageNodeView::kind)
                .doesNotContain("diff", "finding");
        mvc.perform(get("/api/issues/{id}", issue)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.detail.resultId").value(failed))
                .andExpect(jsonPath("$.detail.runId").value(first));
        mvc.perform(get("/api/lineage/finding:{id}/impact", issue)).andExpect(status().isOk())
                .andExpect(jsonPath("$.nodes.length()").value(1))
                .andExpect(jsonPath("$.nodes[0].metadata.runId").value(first))
                .andExpect(jsonPath("$.edges[0].kind").value("BLOCKS"));
        var original = lineage.impact("run:" + first + ":" + failed, 6);
        assertThat(original.nodes()).extracting(LineageNodeView::kind)
                .containsExactlyInAnyOrder("diff", "finding", "gate");
        assertThat(lineage.impact("diff:" + failed, 6).nodes()).extracting(LineageNodeView::key)
                .contains("finding:" + issue);
        assertThat(lineage.impact("run:" + second + ":" + failed, 6).nodes()).isEmpty();
    }

    private long insertRun(long suite) {
        return jdbc.sql("insert into test_run(suite_id, status) values (?, 'SUCCESS') returning id")
                .param(suite).query(Long.class).single();
    }

    private long insertResult(long suite, long run, String status) {
        return jdbc.sql("""
                insert into test_result(run_id, query_case_id, engine_profile_id, status)
                select ?, c.id, e.id, ? from query_case c cross join engine_profile e
                where c.suite_id = ? and c.query_id = 'B05' and e.name = 'neo4j' returning id
                """).params(run, status, suite).query(Long.class).single();
    }

    @Test
    void coversRealSuiteAndIsolatesFailuresWithinOneRun() throws Exception {
        assertThat(lineage.impact("contract:B05", 6).nodes()).isEmpty();
        long suite = suites.importPack("movie-dw").suiteId();
        entities.flush();
        var matrix = lineage.coverage(suite);
        assertThat(matrix.contracts()).hasSize(17);
        assertThat(matrix.engines()).containsExactly("postgres", "hive", "neo4j");
        assertThat(matrix.cells().values().stream().flatMap(row -> row.values().stream())
                .filter(CoverageCell::covered)).hasSize(33);
        assertThat(matrix.cells().get("B03").get("neo4j")).isEqualTo(new CoverageCell(false, "MISSING", null));
        assertThat(matrix.cells().get("B05").get("neo4j")).isEqualTo(new CoverageCell(true, "PENDING", null));

        long run = insertRun(suite);
        jdbc.sql("""
                insert into test_result(run_id, query_case_id, engine_profile_id, status)
                select ?, c.id, e.id, case when e.name = 'neo4j' then 'PASS' else 'FAIL' end
                from query_case c cross join engine_profile e
                where c.suite_id = ? and c.query_id in ('B05','B01')
                """).params(run, suite).update();
        acceptance.onRunFinished(run);
        entities.flush();
        var result = lineage.impact("contract:B05", 6);
        assertThat(result.nodes()).extracting(LineageNodeView::kind).containsExactlyInAnyOrder(
                "impl", "impl", "impl", "run", "run", "run", "diff", "diff", "finding", "finding", "gate");
        assertThat(result.edges()).filteredOn(e -> e.kind().equals("BLOCKS")).hasSize(2);
        assertThat(result.nodes()).noneMatch(n -> n.label().contains("B01"));
        assertThat(lineage.impact("table:product", 1).nodes()).extracting(LineageNodeView::key)
                .containsExactly("contract:B02", "contract:B03", "contract:B04", "contract:B13");
        assertThat(lineage.impact("table:entity_genre", 1).nodes()).extracting(LineageNodeView::key)
                .contains("contract:B09", "contract:S02");
        assertThat(lineage.coverage(suite).cells().get("B05").get("neo4j").status()).isEqualTo("PASS");
        mvc.perform(get("/api/lineage/contract:B05/impact").param("maxDepth", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.nodes.length()").value(3))
                .andExpect(jsonPath("$.truncated").value(true));
        mvc.perform(get("/api/lineage/contract:B05/impact").param("maxDepth", "-1"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(get("/api/lineage/coverage/{suiteId}", suite))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contracts.length()").value(17))
                .andExpect(jsonPath("$.engines[0]").value("postgres"))
                .andExpect(jsonPath("$.engines[1]").value("hive"))
                .andExpect(jsonPath("$.engines[2]").value("neo4j"))
                .andExpect(jsonPath("$.cells.B05.neo4j.covered").value(true))
                .andExpect(jsonPath("$.cells.B05.neo4j.status").value("PASS"))
                .andExpect(jsonPath("$.cells.B03.neo4j.covered").value(false))
                .andExpect(jsonPath("$.cells.B03.neo4j.status").value("MISSING"));
        mvc.perform(get("/api/lineage/mermaid/{suiteId}", suite))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string(containsString("flowchart LR")))
                .andExpect(content().string(containsString("contract: B05")))
                .andExpect(content().string(containsString("BLOCKS")));
        jdbc.sql("insert into issue(run_id, case_id, engine, title) values (?, 'B05', 'neo4j', 'Manual check')")
                .param(run).update();
        var manual = lineage.impact("impl:B05:neo4j", 6);
        assertThat(manual.nodes()).extracting(LineageNodeView::label).contains("Manual check");
        assertThat(manual.edges()).noneMatch(e -> e.kind().equals("BLOCKS"));
        String mermaid = lineage.toMermaid(suite);
        assertThat(mermaid).contains("BLOCKS", "contract: B05", "gate:");
        Files.writeString(Path.of("target", "lineage-test.mmd"), mermaid);
    }
}

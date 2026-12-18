package com.example.datatrust.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.suite.QueryCase;
import com.example.datatrust.suite.QueryCaseRepository;
import com.example.datatrust.suite.SuiteYamlParser;
import com.example.datatrust.suite.TestResult;
import com.example.datatrust.suite.TestResultRepository;
import com.example.datatrust.suite.TestSuiteRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 组装层端到端：导入套件 → 触发运行 → 查询状态。
 *
 * <p>当前没有 {@code RunOrchestrator} 实现，兜底编排器会把运行标记为 {@code FAILED}。
 * 这个测试同时锁定了该行为，M3 接入真实编排后应改为断言 {@code SUCCESS}。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class SuiteAndRunApiTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    TestSuiteRepository suites;

    @Autowired
    QueryCaseRepository cases;

    @Autowired
    EngineProfileRepository engines;

    @Autowired
    TestResultRepository results;

    @Test
    void importsPackThenCreatesAndReadsARun() throws Exception {
        mvc.perform(post("/api/suites/import"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("movie-dw"))
                .andExpect(jsonPath("$.cases").value(17))
                .andExpect(jsonPath("$.implementations").value(33));

        mvc.perform(get("/api/suites"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("movie-dw"))
                .andExpect(jsonPath("$[0].cases").value(17));

        MvcResult created = mvc.perform(post("/api/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.totalCases").value(17))
                .andReturn();

        JsonNode body = json.readTree(created.getResponse().getContentAsString());
        long runId = body.path("id").asLong();
        assertThat(runId).isPositive();

        mvc.perform(get("/api/runs/" + runId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.run.status").value("FAILED"))
                .andExpect(jsonPath("$.progress.state").value("FAILED"))
                .andExpect(jsonPath("$.counts.PASS").value(0));

        mvc.perform(get("/api/runs/" + runId + "/results"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        mvc.perform(get("/api/runs/" + runId + "/diff"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        mvc.perform(get("/api/runs/" + runId + "/assertions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void suiteCasesExposeEnginesAndImplementationCounts() throws Exception {
        MvcResult imported = mvc.perform(post("/api/suites/import"))
                .andExpect(status().isOk())
                .andReturn();
        long suiteId = json.readTree(imported.getResponse().getContentAsString())
                .path("suiteId").asLong();

        mvc.perform(get("/api/suites/" + suiteId + "/cases"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(17))
                .andExpect(jsonPath("$[0].queryId").value("B01"))
                .andExpect(jsonPath("$[0].engines", hasItem("postgres")))
                .andExpect(jsonPath("$[0].implementations").value(3));
    }

    @Test
    void reimportingTheSameVersionIsIdempotent() throws Exception {
        mvc.perform(post("/api/suites/import")).andExpect(status().isOk());
        mvc.perform(post("/api/suites/import"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(false))
                .andExpect(jsonPath("$.cases").value(17));

        mvc.perform(get("/api/suites"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void unknownRunReturns404WithErrorModel() throws Exception {
        mvc.perform(get("/api/runs/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.traceId").exists());
    }

    @Test
    void unknownPackReturns404() throws Exception {
        mvc.perform(post("/api/suites/import").param("packId", "no-such-pack"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PACK_NOT_FOUND"));
    }

    @Test
    void pathTraversalPackIdIsRejected() throws Exception {
        mvc.perform(post("/api/suites/import").param("packId", "../.."))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void runOnUnknownSuiteReturns404() throws Exception {
        mvc.perform(post("/api/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"suiteId\":999999}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void enginesAreRegisteredFromThePackOnStartup() throws Exception {
        mvc.perform(get("/api/engines"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[*].name", hasItem("postgres")))
                .andExpect(jsonPath("$[*].name", hasItem("hive")))
                .andExpect(jsonPath("$[*].name", hasItem("neo4j")))
                .andExpect(jsonPath("$[*].type", hasItem("POSTGRES")))
                .andExpect(jsonPath("$[*].enabled", hasItem(true)));
    }

    @Test
    void packStatusReportsWhichFilesAreStillMissing() throws Exception {
        // 各引擎分批交付，按本次检出的契约文件核对接口，不固定缺失数；
        // 同时核对已交付的 postgres 查询文件确实存在。
        Path pack = Path.of("../packs/movie-dw");
        var suite = new SuiteYamlParser().parse(pack.resolve("suite.yaml"));
        var queries = suite.cases().stream().flatMap(query -> query.implementations().stream()).toList();
        assertThat(queries).filteredOn(impl -> impl.engine().equals("postgres")).hasSize(11)
                .allMatch(impl -> Files.isRegularFile(pack.resolve(impl.file())));
        var missing = queries.stream().map(impl -> impl.file())
                .filter(file -> !Files.isRegularFile(pack.resolve(file))).toList();
        String expected = missing.isEmpty() ? "OK"
                : missing.size() == suite.implementationCount() ? "MISSING" : "PARTIAL";
        mvc.perform(get("/api/packs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value("movie-dw"))
                .andExpect(jsonPath("$[0].cases").value(17))
                .andExpect(jsonPath("$[0].implementations").value(33))
                .andExpect(jsonPath("$[0].checks[?(@.label == 'golden')].status", hasItem("OK")))
                .andExpect(jsonPath("$[0].checks[?(@.label == '查询实现')].status", hasItem(expected)))
                .andExpect(jsonPath("$[0].missing", equalTo(missing.stream().distinct().limit(12).toList())))
                .andExpect(jsonPath("$[0].missingTotal").value(missing.size()));
    }

    @Test
    void packStatusForUnknownPackReturns404() throws Exception {
        mvc.perform(get("/api/packs/no-such-pack"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PACK_NOT_FOUND"));
    }

    @Test
    void issuesEndpointReturnsAnArray() throws Exception {
        mvc.perform(get("/api/issues"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    void gateBlocksARunThatProducedNoResults() throws Exception {
        mvc.perform(post("/api/suites/import")).andExpect(status().isOk());

        MvcResult created = mvc.perform(post("/api/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isAccepted())
                .andReturn();
        long runId = json.readTree(created.getResponse().getContentAsString()).path("id").asLong();

        mvc.perform(post("/api/gates/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"runId\":" + runId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runId").value(runId))
                .andExpect(jsonPath("$.decision").value("BLOCK"))
                .andExpect(jsonPath("$.reasons[*].code", hasItem("CASE_NOT_EXECUTED")))
                .andExpect(jsonPath("$.counts.BLOCKER").isNumber());

        mvc.perform(get("/api/gates/" + runId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("BLOCK"));
    }

    @Test
    void diffViewPutsGoldenAndEngineRowsSideBySide() throws Exception {
        mvc.perform(post("/api/suites/import")).andExpect(status().isOk());
        assertThat(suites.findTopByOrderByCreatedAtDesc().orElseThrow().getDefinition())
                .contains("packs/movie-dw");
        long suiteId = suites.findTopByOrderByCreatedAtDesc().orElseThrow().getId();
        QueryCase b01 = cases.findBySuiteIdAndQueryId(suiteId, "B01").orElseThrow();
        EngineProfile postgres = engines.findByName("postgres").orElseThrow();
        EngineProfile hive = engines.findByName("hive").orElseThrow();

        MvcResult created = mvc.perform(post("/api/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"suiteId\":" + suiteId + "}"))
                .andExpect(status().isAccepted())
                .andReturn();
        long runId = json.readTree(created.getResponse().getContentAsString()).path("id").asLong();

        JsonNode golden = json.readTree(Path.of("../packs/movie-dw/golden/B01.json").toFile());
        List<List<Object>> rows = json.convertValue(golden.path("rows"), new TypeReference<>() { });
        List<List<Object>> drifted = new ArrayList<>(rows);
        List<Object> first = new ArrayList<>(drifted.get(0));
        first.set(1, ((Number) first.get(1)).longValue() + 1);
        drifted.set(0, first);

        results.save(result(runId, b01.getId(), postgres.getId(), "FAIL", drifted));
        results.save(result(runId, b01.getId(), hive.getId(), "PASS", rows));

        mvc.perform(get("/api/runs/" + runId + "/diff"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].caseId").value("B01"))
                .andExpect(jsonPath("$[0].diff.summary.total").value(rows.size()))
                .andExpect(jsonPath("$[0].diff.summary.mismatch").value(1))
                .andExpect(jsonPath("$[0].diff.rows.length()").value(1))
                .andExpect(jsonPath("$[0].diff.rows[0].status").value("MISMATCH"))
                .andExpect(jsonPath("$[0].diff.rows[0].postgres.year").value(((Number) first.get(0)).longValue()))
                .andExpect(jsonPath("$[0].diff.rows[0].hive.year").value(((Number) first.get(0)).longValue()));
    }

    private TestResult result(long runId, long caseId, long engineId, String status, List<List<Object>> rows) {
        TestResult row = new TestResult();
        row.setRunId(runId);
        row.setQueryCaseId(caseId);
        row.setEngineProfileId(engineId);
        row.setStatus(status);
        row.setActual(json.valueToTree(rows).toString());
        return row;
    }

    @Test
    void gateOnAnUnknownRunReturns404() throws Exception {
        mvc.perform(post("/api/gates/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"runId\":999999}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void latestGateIs404BeforeAnyEvaluation() throws Exception {
        mvc.perform(post("/api/suites/import")).andExpect(status().isOk());

        MvcResult created = mvc.perform(post("/api/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isAccepted())
                .andReturn();
        long runId = json.readTree(created.getResponse().getContentAsString()).path("id").asLong();

        mvc.perform(get("/api/gates/" + runId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void manualIssueIsCreatedAsOpenWithAnEvent() throws Exception {
        mvc.perform(post("/api/suites/import")).andExpect(status().isOk());

        MvcResult created = mvc.perform(post("/api/issues")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "title": "人工复核发现 B01 缺 2019 年",
                                  "severity": "high",
                                  "caseId": "b01",
                                  "engine": "POSTGRES",
                                  "description": "评审时人工发现",
                                  "actor": "M1"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.severity").value("HIGH"))
                .andExpect(jsonPath("$.caseId").value("B01"))
                .andExpect(jsonPath("$.engine").value("postgres"))
                .andExpect(jsonPath("$.title").value("人工复核发现 B01 缺 2019 年"))
                .andExpect(jsonPath("$.detail.source").value("manual"))
                .andExpect(jsonPath("$.detail.description").value("评审时人工发现"))
                .andReturn();
        long issueId = json.readTree(created.getResponse().getContentAsString()).path("id").asLong();

        mvc.perform(get("/api/issues/" + issueId + "/events"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].toStatus").value("OPEN"))
                .andExpect(jsonPath("$[0].actor").value("M1"))
                .andExpect(jsonPath("$[0].note").value("人工登记"));

        mvc.perform(get("/api/issues"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem((int) issueId)));
    }

    @Test
    void manualIssueValidatesInput() throws Exception {
        mvc.perform(post("/api/suites/import")).andExpect(status().isOk());

        mvc.perform(post("/api/issues")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"severity\":\"HIGH\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        mvc.perform(post("/api/issues")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"x\",\"severity\":\"URGENT\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        mvc.perform(post("/api/issues")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"x\",\"engine\":\"mysql\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        mvc.perform(post("/api/issues")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"x\",\"caseId\":\"Z99\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        mvc.perform(post("/api/issues")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"x\",\"runId\":999999}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
}

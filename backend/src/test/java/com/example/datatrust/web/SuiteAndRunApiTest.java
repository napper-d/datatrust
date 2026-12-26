package com.example.datatrust.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.report.Report;
import com.example.datatrust.report.ReportRepository;
import com.example.datatrust.suite.QueryCase;
import com.example.datatrust.suite.QueryCaseRepository;
import com.example.datatrust.suite.SuiteYamlParser;
import com.example.datatrust.suite.TestResult;
import com.example.datatrust.suite.TestResultRepository;
import com.example.datatrust.suite.TestRun;
import com.example.datatrust.suite.TestRunRepository;
import com.example.datatrust.suite.TestSuiteRepository;
import com.example.datatrust.testsupport.PackFacts;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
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
 * <p>M3 已接入真实 JMS 编排：创建运行后异步执行，本测试等待运行到终态并断言
 * {@code SUCCESS}。需要“没有编排器参与”的场景改为直接通过 Repository 造运行。
 */
// 测试默认关闭 @JmsListener（见 src/test/resources/application.properties）；这个类要真实跑编排，所以显式打开。
@SpringBootTest(properties = "spring.jms.listener.auto-startup=true")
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

    @Autowired
    TestRunRepository runs;

    @Autowired
    ReportRepository reports;

    /** 期望值来自 pack 原始 YAML 的独立读取；pack 增删用例/实现/规则时本类无需改数字。 */
    private final PackFacts facts = PackFacts.movieDw();

    @Test
    void importsPackThenCreatesAndReadsARun() throws Exception {
        mvc.perform(post("/api/suites/import"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(facts.id()))
                .andExpect(jsonPath("$.cases").value(facts.caseCount()))
                .andExpect(jsonPath("$.implementations").value(facts.implementationCount()));

        mvc.perform(get("/api/suites"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value(facts.id()))
                .andExpect(jsonPath("$[0].cases").value(facts.caseCount()));

        MvcResult created = mvc.perform(post("/api/runs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.totalCases").value(facts.caseCount()))
                .andReturn();

        JsonNode body = json.readTree(created.getResponse().getContentAsString());
        long runId = body.path("id").asLong();
        assertThat(runId).isPositive();

        JsonNode detail = awaitTerminal(runId);
        assertThat(detail.path("run").path("status").asText()).isEqualTo("SUCCESS");
        assertThat(detail.path("run").path("totalCases").asInt()).isEqualTo(facts.caseCount());
        assertThat(detail.path("run").path("completedCases").asInt()).isEqualTo(facts.caseCount());
        assertThat(detail.path("progress").path("state").asText()).isEqualTo("SUCCESS");
        assertThat(detail.path("progress").path("completed").asInt()).isEqualTo(facts.caseCount());

        mvc.perform(get("/api/runs/" + runId + "/results"))
                .andExpect(status().isOk())
                // CaseRunner 为每个声明的 (用例, 引擎) 实现各落一条结果。
                .andExpect(jsonPath("$.length()").value(facts.implementationCount()));

        mvc.perform(get("/api/runs/" + runId + "/diff"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());

        // 运行先落终态 SUCCESS，监听线程随后执行验收收尾（断言 → 问题台账 → Gate），所以这里等断言写入。
        int ruleCount = facts.ruleCount();
        JsonNode assertions = awaitAssertions(runId, ruleCount);
        assertThat(assertions.size()).isEqualTo(ruleCount);
        assertThat(assertions.get(0).path("ruleId").asText()).isEqualTo(facts.ruleIds().get(0));
        assertThat(assertions.get(0).path("ruleType").asText()).isEqualTo(facts.ruleTypes().get(0));
        assertThat(assertions.get(0).path("evidence").path("scope").asText()).isEqualTo("sample");
        assertThat(assertions.get(ruleCount - 1).path("ruleId").asText())
                .isEqualTo(facts.ruleIds().get(ruleCount - 1));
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
                .andExpect(jsonPath("$.length()").value(facts.caseCount()))
                .andExpect(jsonPath("$[0].queryId").value(facts.caseIds().get(0)))
                .andExpect(jsonPath("$[0].engines", hasItem(facts.enginesOf(facts.caseIds().get(0)).get(0))))
                .andExpect(jsonPath("$[0].implementations").value(facts.enginesOf(facts.caseIds().get(0)).size()));
    }

    @Test
    void reimportingTheSameVersionIsIdempotent() throws Exception {
        mvc.perform(post("/api/suites/import")).andExpect(status().isOk());
        mvc.perform(post("/api/suites/import"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(false))
                .andExpect(jsonPath("$.cases").value(facts.caseCount()));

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
        var enginesResponse = mvc.perform(get("/api/engines"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(facts.engineCount()))
                .andExpect(jsonPath("$[*].type", hasItem("JDBC")))
                .andExpect(jsonPath("$[*].enabled", hasItem(true)));
        for (String engine : facts.engines()) {
            enginesResponse.andExpect(jsonPath("$[*].name", hasItem(engine)));
        }
    }

    @Test
    void packStatusReportsWhichFilesAreStillMissing() throws Exception {
        // 各引擎分批交付，按本次检出的契约文件核对接口，不固定缺失数；
        // 同时核对已交付的 postgres 查询文件确实存在。
        Path pack = Path.of("../packs/movie-dw");
        var suite = new SuiteYamlParser().parse(pack.resolve("suite.yaml"));
        var queries = suite.cases().stream().flatMap(query -> query.implementations().stream()).toList();
        assertThat(queries).filteredOn(impl -> impl.engine().equals("postgres"))
                .hasSize(facts.engineCount("postgres"))
                .allMatch(impl -> Files.isRegularFile(pack.resolve(impl.file())));
        var missing = queries.stream().map(impl -> impl.file())
                .filter(file -> !Files.isRegularFile(pack.resolve(file))).toList();
        String expected = missing.isEmpty() ? "OK"
                : missing.size() == suite.implementationCount() ? "MISSING" : "PARTIAL";
        mvc.perform(get("/api/packs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(facts.id()))
                .andExpect(jsonPath("$[0].cases").value(facts.caseCount()))
                .andExpect(jsonPath("$[0].implementations").value(facts.implementationCount()))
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
        long suiteId = suites.findTopByOrderByCreatedAtDesc().orElseThrow().getId();

        // 直接造一个没有任何结果的运行：不经过编排器，避免 M3 的真实 JMS 编排异步写结果造成竞态。
        long runId = saveRunWithoutOrchestrator(suiteId);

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

        // 不经过编排器：本测试自己写 B01 的三条结果，避免异步编排同时 upsert 同一批行。
        long runId = saveRunWithoutOrchestrator(suiteId);

        JsonNode golden = json.readTree(Path.of("../packs/movie-dw/golden/B01.json").toFile());
        List<List<Object>> rows = json.convertValue(golden.path("rows"), new TypeReference<>() { });
        List<List<Object>> drifted = new ArrayList<>(rows);
        List<Object> first = new ArrayList<>(drifted.get(0));
        first.set(1, ((Number) first.get(1)).longValue() + 1);
        drifted.set(0, first);

        results.save(result(runId, b01.getId(), postgres.getId(), "FAIL", drifted));
        results.save(result(runId, b01.getId(), hive.getId(), "PASS", rows));

        String dataPath = "/api/runs/" + runId + "/cases/B01/rows";
        mvc.perform(get(dataPath).param("source", "postgres").param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.columns[0]").value("year"))
                .andExpect(jsonPath("$.rows.length()").value(1))
                .andExpect(jsonPath("$.total").value(rows.size()))
                .andExpect(jsonPath("$.rows[0][1]").value(((Number) first.get(1)).intValue()));
        mvc.perform(get(dataPath).param("source", "golden"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[0][1]").value(((Number) rows.get(0).get(1)).intValue()));
        mvc.perform(get(dataPath).param("source", "hive").param("offset", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.length()").value(rows.size() - 1));
        mvc.perform(get(dataPath).param("source", "neo4j")).andExpect(status().isNotFound());
        mvc.perform(get(dataPath).param("source", "hive").param("limit", "501"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(dataPath).param("source", "postgres").param("offset", "-1"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(dataPath).param("source", "postgres").param("limit", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(get(dataPath).param("source", "postgres").param("offset", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(get(dataPath))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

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
        long suiteId = suites.findTopByOrderByCreatedAtDesc().orElseThrow().getId();

        // 不经过编排器：真实编排成功收尾会自动判 Gate，这里要验证的是“还没判过”的 404。
        long runId = saveRunWithoutOrchestrator(suiteId);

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

    @Test
    void reportExportRendersJsonAndMarkdownAndKeepsOneRowPerFormat() throws Exception {
        mvc.perform(post("/api/suites/import")).andExpect(status().isOk());
        long suiteId = suites.findTopByOrderByCreatedAtDesc().orElseThrow().getId();
        long runId = saveRunWithoutOrchestrator(suiteId);
        mvc.perform(post("/api/gates/evaluate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"runId\":" + runId + "}"))
                .andExpect(status().isOk());

        MvcResult jsonExport = mvc.perform(get("/api/reports/" + runId))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/json;charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"datatrust-run-" + runId + ".json\""))
                .andReturn();
        JsonNode report = json.readTree(jsonExport.getResponse().getContentAsString(StandardCharsets.UTF_8));
        assertThat(report.path("schemaVersion").asText()).isEqualTo("1.0");
        assertThat(report.path("generatedAt").asText()).isNotBlank();
        assertThat(report.path("run").path("id").asLong()).isEqualTo(runId);
        assertThat(report.path("gate").path("decision").asText()).isEqualTo("BLOCK");
        assertThat(report.path("summary").path("conformanceTotal").asInt()).isZero();
        assertThat(report.path("summary").path("reliabilityTotal").asInt())
                .isEqualTo(report.path("reliability").size());
        assertThat(report.path("conformance").isArray()).isTrue();
        assertThat(report.path("reliability").isArray()).isTrue();
        assertThat(report.path("issues").isArray()).isTrue();
        assertThat(report.path("notes").isArray()).isTrue();

        MvcResult mdExport = mvc.perform(get("/api/reports/" + runId).param("format", "md"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/markdown;charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"datatrust-run-" + runId + ".md\""))
                .andReturn();
        assertThat(mdExport.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .startsWith("# DataTrust 验收报告 · 运行 #" + runId)
                .contains("| Gate 结论 | **BLOCK**")
                .contains("## 1. 结论摘要")
                .contains("## 2. 一致性结果（0 个实现）")
                .contains("## 3. 可靠性断言（")
                .contains("## 4. 本次运行关联的问题单")
                .contains("## 5. 报告范围说明");

        // 重复导出：每次重新渲染并覆盖同一个 (run_id, format) 行，不新增行。
        MvcResult secondJson = mvc.perform(get("/api/reports/" + runId).param("format", "json"))
                .andExpect(status().isOk())
                .andReturn();
        String latestJson = secondJson.getResponse().getContentAsString(StandardCharsets.UTF_8);
        mvc.perform(get("/api/reports/" + runId).param("format", "md")).andExpect(status().isOk());

        List<Report> saved = reports.findAll().stream()
                .filter(row -> row.getRunId().equals(runId))
                .toList();
        assertThat(saved).hasSize(2);
        assertThat(saved).extracting(Report::getFormat).containsExactlyInAnyOrder("json", "md");
        assertThat(saved.stream().filter(row -> row.getFormat().equals("json")).findFirst().orElseThrow().getContent())
                .isEqualTo(latestJson);
    }

    @Test
    void reportExportRejectsUnknownRunAndUnsupportedFormat() throws Exception {
        mvc.perform(get("/api/reports/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        mvc.perform(post("/api/suites/import")).andExpect(status().isOk());
        long suiteId = suites.findTopByOrderByCreatedAtDesc().orElseThrow().getId();
        long runId = saveRunWithoutOrchestrator(suiteId);

        mvc.perform(get("/api/reports/" + runId).param("format", "pdf"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.details.allowed[0]").value("json"))
                .andExpect(jsonPath("$.details.allowed[1]").value("md"));

        assertThat(reports.findAll().stream().filter(row -> row.getRunId().equals(runId)).toList()).isEmpty();
    }

    /** 轮询 GET /api/runs/{id}，直到异步运行进入终态（最多 120 秒；Hive 不可达时 JDBC 重试较慢）。 */
    private JsonNode awaitTerminal(long runId) throws Exception {
        long deadline = System.currentTimeMillis() + 120_000L;
        JsonNode detail = null;
        while (System.currentTimeMillis() < deadline) {
            MvcResult response = mvc.perform(get("/api/runs/" + runId))
                    .andExpect(status().isOk())
                    .andReturn();
            detail = json.readTree(response.getResponse().getContentAsString());
            String state = detail.path("run").path("status").asText();
            if (state.equals("SUCCESS") || state.equals("FAILED") || state.equals("CANCELLED")) {
                return detail;
            }
            Thread.sleep(50L);
        }
        throw new AssertionError("运行 " + runId + " 在 120 秒内没有到终态，最后状态：" + detail);
    }

    /**
     * 轮询 GET /api/runs/{id}/assertions，直到收尾写入的断言可见（最多 30 秒）。
     * 规范库可达时全部 PASS，不可达时记 SKIPPED；断言在运行终态之后异步写入，不能立刻断言。
     */
    private JsonNode awaitAssertions(long runId, int expected) throws Exception {
        long deadline = System.currentTimeMillis() + 30_000L;
        JsonNode last = null;
        while (System.currentTimeMillis() < deadline) {
            MvcResult response = mvc.perform(get("/api/runs/" + runId + "/assertions"))
                    .andExpect(status().isOk())
                    .andReturn();
            last = json.readTree(response.getResponse().getContentAsString());
            if (last.size() >= expected) {
                return last;
            }
            Thread.sleep(50L);
        }
        return last;
    }

    /** 直接落一条 PENDING 运行，不调用 RunOrchestrator：给只关心读侧/Gate 的测试用。 */
    private long saveRunWithoutOrchestrator(long suiteId) {
        TestRun run = new TestRun();
        run.setSuiteId(suiteId);
        run.setStatus("PENDING");
        run.setTriggeredBy("MANUAL");
        run.setContractVersion(facts.version());
        run.setTotalCases(facts.caseCount());
        run.setCompletedCases(0);
        run.setSummary("{}");
        return runs.save(run).getId();
    }
}

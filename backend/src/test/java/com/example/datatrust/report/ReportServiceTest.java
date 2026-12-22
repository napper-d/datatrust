package com.example.datatrust.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.datatrust.gate.GateReason;
import com.example.datatrust.gate.GateService;
import com.example.datatrust.issue.IssueService;
import com.example.datatrust.suite.QueryCase;
import com.example.datatrust.suite.QueryCaseRepository;
import com.example.datatrust.suite.RunService;
import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import com.example.datatrust.web.dto.AssertionResultView;
import com.example.datatrust.web.dto.GateView;
import com.example.datatrust.web.dto.IssueView;
import com.example.datatrust.web.dto.RunResultView;
import com.example.datatrust.web.dto.RunSummary;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ReportServiceTest {

    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private RunService runs;
    private QueryCaseRepository cases;
    private IssueService issues;
    private GateService gates;
    private ReportRepository reports;
    private ReportService service;

    @BeforeEach
    void setUp() {
        runs = mock(RunService.class);
        cases = mock(QueryCaseRepository.class);
        issues = mock(IssueService.class);
        gates = mock(GateService.class);
        reports = mock(ReportRepository.class);
        service = new ReportService(
                runs,
                cases,
                issues,
                gates,
                reports,
                List.of(new JsonReportRenderer(json), new MarkdownReportRenderer()));
    }

    @Test
    void exportsJsonByDefaultAndPersistsSnapshot() throws Exception {
        Instant created = Instant.parse("2026-12-22T11:22:30Z");
        Instant decided = Instant.parse("2026-12-22T11:23:15Z");
        when(runs.summary(14L)).thenReturn(new RunSummary(
                14L, 1L, "movie-dw", "SUCCESS", "MANUAL", "20261202", "p0", "bb75b15",
                17, 17, "BLOCK", 33, 0, 0, 17, 0, 0,
                List.of("postgres", "hive", "neo4j"), created, created, created.plusSeconds(42)));
        when(runs.results(14L)).thenReturn(List.of(
                result(3L, "B02", "postgres", "FAIL", null),
                result(2L, "B01", "postgres", "PASS", null),
                result(1L, "B01", "hive", "PASS", "case=B01, engine=HIVE: connection refused")));
        when(runs.assertions(14L)).thenReturn(List.of(
                assertion(11L, "PK_product_asin", "PASS", "{\"value\":0,\"violations\":0}",
                        "{\"scope\":\"sample\",\"threshold\":\"violations = 0\",\"sampleSize\":10228,"
                                + "\"message\":\"PK_product_asin：product 发现 0 条违规\"}"),
                assertion(12L, "null_entity_year", "FAIL", "{\"value\":\"1.00%\"}",
                        "{\"scope\":\"sample\",\"threshold\":\"≤ 65.00%\",\"sampleSize\":5000}")));

        QueryCase b01 = new QueryCase();
        b01.setQueryId("B01");
        b01.setTitle("年度电影数");
        QueryCase b02 = new QueryCase();
        b02.setQueryId("B02");
        b02.setTitle("年度评论量与均分");
        when(cases.findBySuiteIdOrderByQueryIdAsc(1L)).thenReturn(List.of(b01, b02));

        GateView gate = new GateView(
                14L, "BLOCK", 67, "阻断", decided,
                List.of(GateReason.blocker("CASE_FAILED", "B02 on postgres 结果与 golden 不一致",
                        Map.of("caseId", "B02"))),
                Map.of("blockOnCaseFailure", true),
                Map.of("BLOCKER", 1, "WARNING", 0),
                new GateView.LayerScore(2, 3),
                new GateView.LayerScore(1, 2));
        when(gates.latest(14L)).thenReturn(Optional.of(gate));

        IssueView manual = new IssueView(
                40L, "B01", "postgres", "HIGH", "OPEN", "人工复核 B01", "20261202",
                14L, 14L, created, created, json.readTree("{\"source\":\"manual\"}"));
        IssueView auto = new IssueView(
                41L, "B02", "postgres", "HIGH", "OPEN", "B02 on postgres 结果与 golden 不一致", "20261202",
                14L, 14L, created, created, json.readTree("{\"resultId\":3}"));
        IssueView otherRun = new IssueView(
                42L, "B03", "hive", "HIGH", "CLOSED", "旧运行问题", "20261202",
                12L, 13L, created, created, json.readTree("{\"resultId\":99}"));
        when(issues.list(null, null, null)).thenReturn(List.of(manual, otherRun, auto));

        when(reports.findByRunIdAndFormat(14L, "json")).thenReturn(Optional.empty());
        when(reports.save(any(Report.class))).thenAnswer(invocation -> {
            Report report = invocation.getArgument(0);
            report.setId(1L);
            return report;
        });

        ReportExport export = service.export(14L, null);

        assertThat(export.format()).isEqualTo("json");
        assertThat(export.contentType()).isEqualTo("application/json;charset=UTF-8");
        assertThat(export.filename()).isEqualTo("datatrust-run-14.json");

        JsonNode body = json.readTree(export.content());
        assertThat(body.path("schemaVersion").asText()).isEqualTo("1.0");
        assertThat(body.path("generatedAt").asText()).isEqualTo(export.generatedAt().toString());
        assertThat(body.path("run").path("id").asLong()).isEqualTo(14L);
        assertThat(body.path("run").path("passedCases").asInt()).isEqualTo(17);
        assertThat(body.path("gate").path("decision").asText()).isEqualTo("BLOCK");
        assertThat(body.path("gate").path("score").asInt()).isEqualTo(67);
        assertThat(body.path("summary").path("conformancePassed").asInt()).isEqualTo(2);
        assertThat(body.path("summary").path("conformanceTotal").asInt()).isEqualTo(3);
        assertThat(body.path("summary").path("reliabilityPassed").asInt()).isEqualTo(1);
        assertThat(body.path("summary").path("reliabilityTotal").asInt()).isEqualTo(2);
        assertThat(body.path("summary").path("evidenceSources").path("LIVE").asInt()).isEqualTo(3);
        assertThat(body.path("summary").path("issuesTotal").asInt()).isEqualTo(2);
        assertThat(body.path("summary").path("blockers").asInt()).isEqualTo(1);

        assertThat(body.path("conformance")).hasSize(3);
        assertThat(body.path("conformance").get(0).path("caseId").asText()).isEqualTo("B01");
        assertThat(body.path("conformance").get(0).path("engine").asText()).isEqualTo("hive");
        assertThat(body.path("conformance").get(0).path("title").asText()).isEqualTo("年度电影数");
        assertThat(body.path("conformance").get(0).path("errorMessage").asText()).contains("connection refused");
        assertThat(body.path("conformance").get(2).path("caseId").asText()).isEqualTo("B02");
        assertThat(body.path("conformance").get(2).path("status").asText()).isEqualTo("FAIL");

        assertThat(body.path("reliability")).hasSize(2);
        JsonNode first = body.path("reliability").get(0);
        assertThat(first.path("ruleId").asText()).isEqualTo("PK_product_asin");
        assertThat(first.path("observed").asText()).isEqualTo("0");
        assertThat(first.path("threshold").asText()).isEqualTo("violations = 0");
        assertThat(first.path("sampleSize").asInt()).isEqualTo(10228);
        assertThat(first.path("scope").asText()).isEqualTo("sample");
        assertThat(body.path("reliability").get(1).path("observed").asText()).isEqualTo("1.00%");

        assertThat(body.path("issues")).hasSize(2);
        assertThat(body.path("issues").get(0).path("source").asText()).isEqualTo("manual");
        assertThat(body.path("issues").get(1).path("source").asText()).isEqualTo("auto");
        assertThat(body.path("notes").isArray()).isTrue();
        assertThat(body.path("notes").toString()).contains("一次运行（run #14）");

        ArgumentCaptor<Report> saved = ArgumentCaptor.forClass(Report.class);
        verify(reports).save(saved.capture());
        assertThat(saved.getValue().getRunId()).isEqualTo(14L);
        assertThat(saved.getValue().getFormat()).isEqualTo("json");
        assertThat(saved.getValue().getContent()).isEqualTo(export.content());
        assertThat(saved.getValue().getCreatedAt()).isEqualTo(export.generatedAt());
    }

    @Test
    void reRendersMarkdownAndUpdatesExistingSnapshotRow() {
        Instant created = Instant.parse("2026-12-22T11:22:30Z");
        when(runs.summary(14L)).thenReturn(new RunSummary(
                14L, 1L, "movie-dw", "SUCCESS", "MANUAL", "20261202", null, null,
                17, 17, null, 0, 0, 0, 0, 0, 0,
                List.of(), created, null, null));
        when(runs.results(14L)).thenReturn(List.of());
        when(runs.assertions(14L)).thenReturn(List.of());
        when(gates.latest(14L)).thenReturn(Optional.empty());
        when(issues.list(null, null, null)).thenReturn(List.of());
        when(cases.findBySuiteIdOrderByQueryIdAsc(1L)).thenReturn(List.of());

        Report existing = new Report();
        existing.setId(9L);
        existing.setRunId(14L);
        existing.setFormat("md");
        existing.setContent("旧内容");
        existing.setCreatedAt(Instant.parse("2026-12-21T00:00:00Z"));
        when(reports.findByRunIdAndFormat(14L, "md")).thenReturn(Optional.of(existing));
        when(reports.save(any(Report.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ReportExport export = service.export(14L, " MD ");

        assertThat(export.format()).isEqualTo("md");
        assertThat(export.contentType()).isEqualTo("text/markdown;charset=UTF-8");
        assertThat(export.filename()).isEqualTo("datatrust-run-14.md");
        assertThat(export.content())
                .startsWith("# DataTrust 验收报告 · 运行 #14")
                .contains("Gate 尚未评估")
                .contains("## 5. 报告范围说明");

        ArgumentCaptor<Report> saved = ArgumentCaptor.forClass(Report.class);
        verify(reports).save(saved.capture());
        assertThat(saved.getValue()).isSameAs(existing);
        assertThat(saved.getValue().getId()).isEqualTo(9L);
        assertThat(saved.getValue().getFormat()).isEqualTo("md");
        assertThat(saved.getValue().getContent()).isEqualTo(export.content());
        assertThat(saved.getValue().getCreatedAt()).isEqualTo(export.generatedAt());
    }

    @Test
    void rejectsUnsupportedFormatBeforeTouchingTheRun() {
        assertThatThrownBy(() -> service.export(1L, "pdf"))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> {
                    ApiException api = (ApiException) error;
                    assertThat(api.getCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
                    assertThat(api.getMessage()).contains("json / md");
                    assertThat(api.getDetails()).containsEntry("allowed", List.of("json", "md"));
                });

        verifyNoInteractions(runs, cases, issues, gates, reports);
    }

    @Test
    void propagatesRunNotFoundWithoutSavingReport() {
        when(runs.summary(999999L)).thenThrow(
                new ApiException(ErrorCode.NOT_FOUND, "运行不存在：999999", Map.of("runId", 999999L)));

        assertThatThrownBy(() -> service.export(999999L, "json"))
                .isInstanceOf(ApiException.class)
                .satisfies(error -> assertThat(((ApiException) error).getCode()).isEqualTo(ErrorCode.NOT_FOUND));

        verify(reports, never()).save(any());
    }

    private static RunResultView result(Long id, String caseId, String engine, String status, String error) {
        return new RunResultView(
                id, caseId, engine, status, "CONFORMANCE", 120, 12L, "20261202-sample", "LIVE", false, error);
    }

    private AssertionResultView assertion(Long id, String ruleId, String status, String actual, String evidence) {
        try {
            return new AssertionResultView(
                    id, ruleId, "UNIQUENESS", "product", "CRITICAL", status,
                    json.readTree(actual), json.readTree(evidence), Instant.parse("2026-12-22T11:23:14Z"));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}

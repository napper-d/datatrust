package com.example.datatrust.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.datatrust.gate.GateReason;
import com.example.datatrust.web.dto.GateView;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MarkdownReportRendererTest {

    private final MarkdownReportRenderer renderer = new MarkdownReportRenderer();

    @Test
    void rendersSummaryTablesAndTruncatesLongLists() {
        Instant now = Instant.parse("2026-12-22T12:00:00Z");
        List<GateReason> reasons = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            reasons.add(GateReason.blocker("CASE_FAILED", "B0" + i + " on hive 结果与 golden 不一致", Map.of()));
        }
        GateView gate = new GateView(
                14L, "BLOCK", 63, "阻断", now, reasons, Map.of(),
                Map.of("BLOCKER", 8, "WARNING", 0),
                new GateView.LayerScore(2, 3), new GateView.LayerScore(1, 1));

        List<ReportModel.IssueRow> issues = new ArrayList<>();
        for (long i = 1; i <= 15; i++) {
            issues.add(new ReportModel.IssueRow(
                    i, "B0" + i, "hive", "HIGH", "OPEN", "问题 " + i,
                    i == 1 ? "manual" : "auto", 14L, 14L, now, now));
        }

        ReportModel model = new ReportModel(
                "1.0",
                now,
                new ReportModel.RunInfo(
                        14L, 1L, "movie-dw", "SUCCESS", "MANUAL", "20261202", "p0", "abc1234",
                        17, 17, 17, 0, 0, 3, 0, 0,
                        List.of("postgres", "hive", "neo4j"), now, now, now.plusSeconds(40)),
                gate,
                new ReportModel.Summary(
                        2, 3, 1, 1,
                        Map.of("LIVE", 2, "RECORDED", 1, "SYNTHETIC", 0),
                        15, 8, 0),
                List.of(
                        new ReportModel.ConformanceRow(
                                1L, "B01", "年度|电影数\n标题", "hive", "ERROR", "CONFORMANCE", "LIVE",
                                null, null, null, false, "case=B01, engine=HIVE: 连接失败\n重试后仍失败"),
                        new ReportModel.ConformanceRow(
                                2L, "B02", "年度评论量", "postgres", "PASS", "CONFORMANCE", "RECORDED",
                                15, 13L, "20261202-sample", false, null)),
                List.of(new ReportModel.ReliabilityRow(
                        11L, "PK_product_asin", "UNIQUENESS", "product", "CRITICAL", "PASS",
                        "0", "violations = 0", 10228, "sample", "ok", null, null)),
                issues,
                List.of("粒度：一次运行（run #14）；不跨运行汇总。"));

        String markdown = renderer.render(model);

        assertThat(markdown)
                .startsWith("# DataTrust 验收报告 · 运行 #14\n")
                .contains("| 套件 / 契约版本 | movie-dw @ 20261202 |")
                .contains("| Gate 结论 | **BLOCK**（阻断 · 评分 63） |")
                .contains("## 1. 结论摘要")
                .contains("| 一致性（CONFORMANCE） | 2 / 3 |")
                .contains("| 可靠性（RELIABILITY） | 1 / 1 |")
                .contains("证据来源：LIVE 2 · RECORDED 1 · SYNTHETIC 0")
                .contains("### Gate 理由（8 BLOCKER / 0 WARNING，节选前 6 条）")
                .contains("- `BLOCKER` CASE_FAILED：B06 on hive 结果与 golden 不一致")
                .doesNotContain("B07 on hive")
                .contains("其余 2 条见 JSON 的 `gate.reasons`")
                .contains("## 2. 一致性结果（2 个实现）")
                .contains("| B01 | 年度\\|电影数 标题 | hive | ERROR | LIVE | — | — | — |")
                .contains("### 执行错误明细")
                .contains("- `B01` on `hive`：case=B01, engine=HIVE: 连接失败 重试后仍失败")
                .contains("## 3. 可靠性断言（1 条，scope = sample）")
                .contains("| PK_product_asin | UNIQUENESS | product | CRITICAL | PASS | 0 | violations = 0 | 10228 |")
                .contains("## 4. 本次运行关联的问题单")
                .contains("| ISS-001 | B01 | hive | HIGH | OPEN | 问题 1 | 人工 |")
                .contains("| ISS-012 | B012 | hive | HIGH | OPEN | 问题 12 | 自动 |")
                .doesNotContain("| ISS-013 |")
                .contains("其余 3 条")
                .contains("## 5. 报告范围说明");
    }

    @Test
    void rendersEmptyReportWithoutGateResultsOrAssertions() {
        Instant now = Instant.parse("2026-12-22T12:00:00Z");
        ReportModel model = new ReportModel(
                "1.0",
                now,
                new ReportModel.RunInfo(
                        15L, 1L, "movie-dw", "PENDING", "CI", "20261202", null, null,
                        17, 0, 0, 0, 0, 0, 0, 0,
                        List.of(), now, null, null),
                null,
                new ReportModel.Summary(
                        0, 0, 0, 0,
                        new LinkedHashMap<>(Map.of("LIVE", 0, "RECORDED", 0, "SYNTHETIC", 0)),
                        0, 0, 0),
                List.of(),
                List.of(),
                List.of(),
                List.of());

        String markdown = renderer.render(model);

        assertThat(markdown)
                .startsWith("# DataTrust 验收报告 · 运行 #15")
                .contains("| Gate 结论 | 尚未评估 |")
                .contains("| 判定时间 | — |")
                .contains("Gate 尚未评估（没有 gate_result 记录）。")
                .contains("## 2. 一致性结果（0 个实现）")
                .contains("本次运行没有一致性结果。")
                .contains("## 3. 可靠性断言（0 条）")
                .doesNotContain("scope = sample")
                .contains("本次运行没有可靠性断言结果。")
                .contains("## 4. 本次运行关联的问题单")
                .contains("本次运行没有关联问题单。")
                .contains("## 5. 报告范围说明");
    }
}

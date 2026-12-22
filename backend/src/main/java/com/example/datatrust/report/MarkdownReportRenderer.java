package com.example.datatrust.report;

import com.example.datatrust.gate.GateReason;
import com.example.datatrust.web.dto.GateView;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 人读的 Markdown 报告：单次运行摘要、一致性结果、可靠性断言、关联问题单与范围说明。
 */
@Component
public class MarkdownReportRenderer implements ReportRenderer {

    private static final int MAX_GATE_REASONS = 6;
    private static final int MAX_ISSUES = 12;
    private static final List<String> KNOWN_SOURCES = List.of("LIVE", "RECORDED", "SYNTHETIC");

    @Override
    public String format() {
        return "md";
    }

    @Override
    public String render(ReportModel model) {
        StringBuilder out = new StringBuilder(8192);
        ReportModel.RunInfo run = model.run();
        GateView gate = model.gate();
        ReportModel.Summary summary = model.summary();
        List<ReportModel.ReliabilityRow> reliability = model.reliability();
        boolean allSample = !reliability.isEmpty()
                && reliability.stream().allMatch(row -> "sample".equals(row.scope()));

        out.append("# DataTrust 验收报告 · 运行 #").append(run.id()).append("\n\n");
        out.append("| 项目 | 值 |\n|---|---|\n");
        out.append("| 套件 / 契约版本 | ")
                .append(cell(dash(run.suiteName()) + " @ " + dash(run.contractVersion()))).append(" |\n");
        out.append("| 触发方式 | ")
                .append(cell(dash(run.trigger()) + "（构建 " + dash(run.sutBuild())
                        + " · 提交 " + dash(run.sutCommit()) + "）"))
                .append(" |\n");
        out.append("| 运行状态 | ")
                .append(cell(dash(run.status()) + "（" + run.completedCases() + "/" + run.totalCases() + " 用例完成）"))
                .append(" |\n");
        if (gate == null) {
            out.append("| Gate 结论 | 尚未评估 |\n");
            out.append("| 判定时间 | — |\n");
        } else {
            out.append("| Gate 结论 | **").append(dash(gate.decision())).append("**（")
                    .append(cell(dash(gate.label()))).append(" · 评分 ").append(gate.score()).append("） |\n");
            out.append("| 判定时间 | ").append(dash(formatInstant(gate.decidedAt()))).append(" |\n");
        }
        out.append("| 报告生成时间 | ").append(dash(formatInstant(model.generatedAt()))).append(" |\n\n");

        out.append("## 1. 结论摘要\n\n");
        out.append("| 维度 | 通过 / 总数 | 说明 |\n|---|---|---|\n");
        out.append("| 一致性（CONFORMANCE） | ").append(summary.conformancePassed())
                .append(" / ").append(summary.conformanceTotal())
                .append(" | 每个查询实现 vs golden（共 ").append(summary.conformanceTotal()).append(" 个实现项） |\n");
        String reliabilityNote;
        if (allSample) {
            reliabilityNote = "抽样库 smoke，`scope: sample`，不参与 100% 契约口径";
        } else if (reliability.isEmpty()) {
            reliabilityNote = "本次运行没有可靠性断言结果";
        } else {
            reliabilityNote = "样本范围见 §3 各条的 `scope` 字段";
        }
        out.append("| 可靠性（RELIABILITY） | ").append(summary.reliabilityPassed())
                .append(" / ").append(summary.reliabilityTotal())
                .append(" | ").append(reliabilityNote).append(" |\n\n");
        out.append("用例：").append(run.passedCases()).append(" 通过 / ").append(run.failedCases())
                .append(" 失败 / ").append(run.errorCases()).append(" 错误（共 ")
                .append(run.totalCases()).append(" 条契约用例）\n\n");
        out.append("证据来源：").append(evidenceSourceLine(summary.evidenceSources()))
                .append("（SYNTHETIC 不得进入验收运行）\n\n");
        appendGateReasons(out, gate);

        List<ReportModel.ConformanceRow> conformance = model.conformance();
        out.append("## 2. 一致性结果（").append(conformance.size()).append(" 个实现）\n\n");
        if (conformance.isEmpty()) {
            out.append("本次运行没有一致性结果。\n\n");
        } else {
            out.append("| 契约 | 标题 | 引擎 | 结果 | 证据 | 行数 | 耗时 | golden |\n");
            out.append("|---|---|---|---|---|---|---|---|\n");
            for (ReportModel.ConformanceRow row : conformance) {
                out.append("| ").append(cell(dash(row.caseId())))
                        .append(" | ").append(cell(dash(row.title())))
                        .append(" | ").append(cell(dash(row.engine())))
                        .append(" | ").append(cell(dash(row.status())))
                        .append(" | ").append(cell(dash(row.evidenceSource())))
                        .append(" | ").append(row.rowCount() == null ? "—" : row.rowCount())
                        .append(" | ").append(row.elapsedMs() == null ? "—" : row.elapsedMs() + " ms")
                        .append(" | ").append(cell(dash(row.goldenVersion())))
                        .append(" |\n");
            }
            out.append("\n");
            List<ReportModel.ConformanceRow> errors = conformance.stream()
                    .filter(row -> row.errorMessage() != null && !row.errorMessage().isBlank())
                    .toList();
            if (!errors.isEmpty()) {
                out.append("### 执行错误明细\n\n");
                for (ReportModel.ConformanceRow row : errors) {
                    out.append("- `").append(singleLine(row.caseId())).append("` on `")
                            .append(singleLine(row.engine())).append("`：")
                            .append(singleLine(row.errorMessage())).append("\n");
                }
                out.append("\n");
            }
        }

        out.append("## 3. 可靠性断言（").append(reliability.size()).append(" 条");
        if (allSample) {
            out.append("，scope = sample");
        }
        out.append("）\n\n");
        if (reliability.isEmpty()) {
            out.append("本次运行没有可靠性断言结果。\n\n");
        } else {
            out.append("| 规则 | 类型 | 目标 | 严重级别 | 结果 | 实际值 | 阈值 | 样本行数 |\n");
            out.append("|---|---|---|---|---|---|---|---|\n");
            for (ReportModel.ReliabilityRow row : reliability) {
                out.append("| ").append(cell(dash(row.ruleId())))
                        .append(" | ").append(cell(dash(row.ruleType())))
                        .append(" | ").append(cell(dash(row.target())))
                        .append(" | ").append(cell(dash(row.severity())))
                        .append(" | ").append(cell(dash(row.status())))
                        .append(" | ").append(cell(dash(row.observed())))
                        .append(" | ").append(cell(dash(row.threshold())))
                        .append(" | ").append(row.sampleSize() == null ? "—" : row.sampleSize())
                        .append(" |\n");
            }
            out.append("\n");
        }

        List<ReportModel.IssueRow> issues = model.issues();
        out.append("## 4. 本次运行关联的问题单\n\n");
        if (issues.isEmpty()) {
            out.append("本次运行没有关联问题单。\n\n");
        } else {
            out.append("| 问题 | 契约 | 引擎 | 严重级别 | 状态 | 标题 | 来源 |\n");
            out.append("|---|---|---|---|---|---|---|\n");
            for (ReportModel.IssueRow issue : issues.stream().limit(MAX_ISSUES).toList()) {
                out.append("| ").append(issueLabel(issue.id()))
                        .append(" | ").append(cell(dash(issue.caseId())))
                        .append(" | ").append(cell(dash(issue.engine())))
                        .append(" | ").append(cell(dash(issue.severity())))
                        .append(" | ").append(cell(dash(issue.status())))
                        .append(" | ").append(cell(dash(issue.title())))
                        .append(" | ").append("manual".equals(issue.source()) ? "人工" : "自动")
                        .append(" |\n");
            }
            if (issues.size() > MAX_ISSUES) {
                out.append("| …… | | | | | 其余 ").append(issues.size() - MAX_ISSUES).append(" 条 | |\n");
            }
            out.append("\n");
        }

        out.append("## 5. 报告范围说明\n\n");
        out.append("- 粒度：一次运行（run #").append(run.id()).append("）；不跨运行汇总。\n");
        out.append("- 数据：全部来自本次运行的 `test_result`、`assertion_result`、`gate_result`、`issue`。\n");
        out.append("- 证据来源如实记录（LIVE / RECORDED / SYNTHETIC），不把 RECORDED 写成 LIVE。\n");
        if (allSample) {
            out.append("- 可靠性断言在抽样库上执行（`scope: sample`），不参与 100% 契约验收口径。\n");
        } else if (reliability.isEmpty()) {
            out.append("- 本次运行没有可靠性断言结果。\n");
        } else {
            out.append("- 可靠性断言的样本范围见各条 `scope` 字段。\n");
        }
        out.append("- 不含：证据包 ZIP、原始差异明细导出、性能观测（observation）。\n");
        return out.toString();
    }

    private static void appendGateReasons(StringBuilder out, GateView gate) {
        if (gate == null) {
            out.append("Gate 尚未评估（没有 gate_result 记录）。\n\n");
            return;
        }
        List<GateReason> reasons = gate.reasons() == null ? List.of() : gate.reasons();
        if (reasons.isEmpty()) {
            out.append("Gate 无阻断或告警理由。\n\n");
            return;
        }
        Map<String, Integer> counts = gate.counts() == null ? Map.of() : gate.counts();
        int blockers = counts.getOrDefault("BLOCKER", 0);
        int warnings = counts.getOrDefault("WARNING", 0);
        out.append("### Gate 理由（").append(blockers).append(" BLOCKER / ")
                .append(warnings).append(" WARNING");
        if (reasons.size() > MAX_GATE_REASONS) {
            out.append("，节选前 ").append(MAX_GATE_REASONS).append(" 条");
        }
        out.append("）\n\n");
        for (GateReason reason : reasons.stream().limit(MAX_GATE_REASONS).toList()) {
            out.append("- `").append(dash(reason.severity())).append("` ")
                    .append(dash(reason.code())).append("：")
                    .append(singleLine(reason.message())).append("\n");
        }
        if (reasons.size() > MAX_GATE_REASONS) {
            out.append("- ……其余 ").append(reasons.size() - MAX_GATE_REASONS)
                    .append(" 条见 JSON 的 `gate.reasons`\n");
        }
        out.append("\n");
    }

    private static String evidenceSourceLine(Map<String, Integer> sources) {
        Map<String, Integer> safe = sources == null ? Map.of() : sources;
        List<String> parts = new ArrayList<>();
        for (String key : KNOWN_SOURCES) {
            parts.add(key + " " + safe.getOrDefault(key, 0));
        }
        safe.forEach((key, value) -> {
            if (!KNOWN_SOURCES.contains(key)) {
                parts.add(key + " " + value);
            }
        });
        return String.join(" · ", parts);
    }

    private static String formatInstant(Instant instant) {
        return instant == null ? "—" : instant.toString();
    }

    private static String dash(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

    private static String singleLine(String value) {
        if (value == null) {
            return "—";
        }
        return value.replace("\r", " ").replace("\n", " ").trim();
    }

    private static String cell(String value) {
        return singleLine(value).replace("|", "\\|");
    }

    private static String issueLabel(Long id) {
        return id == null ? "—" : String.format(Locale.ROOT, "ISS-%03d", id);
    }
}

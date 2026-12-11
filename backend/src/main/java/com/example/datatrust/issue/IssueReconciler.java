package com.example.datatrust.issue;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.suite.QueryCase;
import com.example.datatrust.suite.QueryCaseRepository;
import com.example.datatrust.suite.TestResult;
import com.example.datatrust.suite.TestResultRepository;
import com.example.datatrust.suite.TestRun;
import com.example.datatrust.suite.TestRunRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 运行结束后把失败结果同步到问题台账。
 *
 * <p>规则（{@code docs/contracts.md} §9.5）：
 * <ul>
 *   <li>去重键：{@code suiteId|caseId|engine|contractVersion}</li>
 *   <li>失败且没有记录 → 建单 {@code OPEN}</li>
 *   <li>失败且已 {@code CLOSED} → 自动重开为 {@code OPEN}</li>
 *   <li>失败且 {@code ACCEPTED} → 只更新“最近出现”，不重开（豁免仍然有效）</li>
 *   <li>通过且为 {@code OPEN}/{@code FIXING} → 自动关闭</li>
 * </ul>
 *
 * <p>只处理 {@code CONFORMANCE} 层的结果；断言结果建单等第二组交付
 * {@code assertion_result} 后调用同一套方法，避免现在猜字段。
 */
@Component
public class IssueReconciler {

    private static final Logger log = LoggerFactory.getLogger(IssueReconciler.class);
    private static final String SYSTEM = "system";

    private final TestRunRepository runs;
    private final TestResultRepository results;
    private final QueryCaseRepository cases;
    private final EngineProfileRepository engines;
    private final IssueRepository issues;
    private final IssueEventRepository events;
    private final ObjectMapper json;

    public IssueReconciler(
            TestRunRepository runs,
            TestResultRepository results,
            QueryCaseRepository cases,
            EngineProfileRepository engines,
            IssueRepository issues,
            IssueEventRepository events,
            ObjectMapper json) {
        this.runs = runs;
        this.results = results;
        this.cases = cases;
        this.engines = engines;
        this.issues = issues;
        this.events = events;
        this.json = json;
    }

    /**
     * @return 发生状态变化（新建 / 重开 / 关闭）的问题条数
     */
    @Transactional
    public int reconcile(long runId) {
        TestRun run = runs.findById(runId).orElse(null);
        if (run == null) {
            log.warn("运行 {} 不存在，跳过问题同步", runId);
            return 0;
        }

        Map<Long, QueryCase> caseById = cases.findBySuiteIdOrderByQueryIdAsc(run.getSuiteId()).stream()
                .collect(Collectors.toMap(QueryCase::getId, c -> c, (a, b) -> a));
        Map<Long, String> engineById = engines.findAll().stream()
                .collect(Collectors.toMap(EngineProfile::getId, EngineProfile::getName, (a, b) -> a));

        int changed = 0;
        for (TestResult result : results.findByRunIdOrderByIdAsc(runId)) {
            if (!"CONFORMANCE".equals(result.getLayer())) {
                continue; // 断言层由第二组接入后再调用
            }
            QueryCase queryCase = caseById.get(result.getQueryCaseId());
            String caseId = queryCase == null ? "?" : queryCase.getQueryId();
            String severity = queryCase == null ? "HIGH" : queryCase.getSeverity();
            String engine = engineById.getOrDefault(result.getEngineProfileId(), "?");
            String dedupKey = dedupKey(run, caseId, engine);
            Issue existing = issues.findByDedupKey(dedupKey).orElse(null);

            if (isFailure(result.getStatus())) {
                changed += raiseOrTouch(run, result, existing, dedupKey, caseId, engine, severity);
            } else if ("PASS".equals(result.getStatus())) {
                changed += closeIfOpen(run, existing);
            }
        }
        return changed;
    }

    private int raiseOrTouch(
            TestRun run,
            TestResult result,
            Issue existing,
            String dedupKey,
            String caseId,
            String engine,
            String severity) {
        if (existing == null) {
            Issue issue = new Issue();
            issue.setRunId(run.getId());
            issue.setResultId(result.getId());
            issue.setSeverity(severity);
            issue.setStatus(IssueStatus.OPEN.name());
            issue.setTitle(title(caseId, engine, result.getStatus()));
            issue.setDetail(detail(run, result, caseId, engine));
            issue.setCaseId(caseId);
            issue.setEngine(engine);
            issue.setContractVersion(version(run));
            issue.setFirstSeenRun(run.getId());
            issue.setLastSeenRun(run.getId());
            issue.setDedupKey(dedupKey);
            Issue saved = issues.save(issue);
            record(saved.getId(), null, IssueStatus.OPEN,
                    "运行 " + run.getId() + " 自动登记：" + result.getStatus());
            return 1;
        }

        existing.setLastSeenRun(run.getId());
        existing.setResultId(result.getId());
        existing.setSeverity(severity);
        existing.setDetail(detail(run, result, caseId, engine));

        IssueStatus current = IssueStatus.parse(existing.getStatus()).orElse(IssueStatus.OPEN);
        if (current == IssueStatus.CLOSED) {
            existing.setStatus(IssueStatus.OPEN.name());
            issues.save(existing);
            record(existing.getId(), IssueStatus.CLOSED, IssueStatus.OPEN,
                    "回归再次失败：运行 " + run.getId());
            return 1;
        }
        // ACCEPTED 保持豁免；OPEN / FIXING 只刷新最近出现
        issues.save(existing);
        return 0;
    }

    private int closeIfOpen(TestRun run, Issue existing) {
        if (existing == null) {
            return 0;
        }
        IssueStatus current = IssueStatus.parse(existing.getStatus()).orElse(IssueStatus.OPEN);
        if (current != IssueStatus.OPEN && current != IssueStatus.FIXING) {
            return 0;
        }
        existing.setStatus(IssueStatus.CLOSED.name());
        existing.setLastSeenRun(run.getId());
        issues.save(existing);
        record(existing.getId(), current, IssueStatus.CLOSED,
                "运行 " + run.getId() + " 通过，自动关闭");
        return 1;
    }

    private void record(Long issueId, IssueStatus from, IssueStatus to, String note) {
        IssueEvent event = new IssueEvent();
        event.setIssueId(issueId);
        event.setFromStatus(from == null ? null : from.name());
        event.setToStatus(to.name());
        event.setActor(SYSTEM);
        event.setNote(note);
        events.save(event);
    }

    private String detail(TestRun run, TestResult result, String caseId, String engine) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("runId", run.getId());
        detail.put("resultId", result.getId());
        detail.put("caseId", caseId);
        detail.put("engine", engine);
        detail.put("status", result.getStatus());
        detail.put("contractVersion", version(run));
        detail.put("rowCount", result.getRowCount());
        detail.put("truncated", result.isTruncated());
        detail.put("hasDiff", result.getDiff() != null && !result.getDiff().isBlank());
        if (result.getErrorMessage() != null) {
            detail.put("errorMessage", result.getErrorMessage());
        }
        try {
            return json.writeValueAsString(detail);
        } catch (JsonProcessingException ex) {
            return "{}";
        }
    }

    private static String title(String caseId, String engine, String status) {
        if ("ERROR".equals(status)) {
            return caseId + " on " + engine + " 执行失败";
        }
        return caseId + " on " + engine + " 结果与 golden 不一致";
    }

    private static boolean isFailure(String status) {
        return "FAIL".equals(status) || "ERROR".equals(status);
    }

    private static String dedupKey(TestRun run, String caseId, String engine) {
        return run.getSuiteId() + "|" + caseId + "|" + engine + "|" + version(run);
    }

    private static String version(TestRun run) {
        String version = run.getContractVersion();
        return version == null || version.isBlank() ? "unknown" : version;
    }
}

package com.example.datatrust.suite;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.compare.ComparisonOutcome;
import com.example.datatrust.executor.spi.EvidenceSource;
import com.example.datatrust.executor.spi.QueryResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code test_result} 的唯一写入入口。
 *
 * <p>为什么必须只有一个入口：这张表有 11 个必填语义字段（层、golden 版本、证据来源、截断标记…），
 * 谁写谁漏。编排层只描述「发生了什么」，字段填充与幂等由这里统一负责。
 *
 * <p>幂等键是 {@code (run_id, query_case_id, engine_profile_id)}，与唯一索引
 * {@code uq_test_result_run_case_engine} 一致；重跑同一单元会更新同一行，不会产生重复证据。
 */
@Service
public class ResultRecorder {

    private static final String CONFORMANCE = "CONFORMANCE";

    private final TestResultRepository results;
    private final EngineProfileRepository engines;
    private final ObjectMapper json;

    public ResultRecorder(
            TestResultRepository results,
            EngineProfileRepository engines,
            ObjectMapper json) {
        this.results = results;
        this.engines = engines;
        this.json = json;
    }

    /** 记录一次可比较的执行结果：{@code PASS} 或 {@code FAIL}。 */
    @Transactional
    public TestResult recordOutcome(
            long runId, CasePlan plan, QueryResult result, List<List<Object>> aligned, ComparisonOutcome outcome) {
        TestResult row = row(runId, plan.queryCaseId(), plan.engine());
        row.setStatus(outcome.pass() ? "PASS" : "FAIL");
        row.setLayer(CONFORMANCE);
        row.setRowCount(result.rowCount());
        row.setElapsedMs(result.elapsedMs());
        row.setResultHash(outcome.resultHash());
        row.setDiff(outcome.pass() ? null : writeJson(outcome.diff()));
        row.setActual(writeJson(aligned));
        row.setErrorMessage(null);
        row.setTruncated(result.truncated());
        row.setEvidenceSource(EvidenceSource.normalize(result.evidenceSource()));
        row.setGoldenVersion(plan.golden().goldenVersion());
        return results.save(row);
    }

    /** 记录执行失败：查询报错、列不匹配、计划组装失败。 */
    @Transactional
    public TestResult recordError(long runId, long queryCaseId, String engine, String message) {
        TestResult row = row(runId, queryCaseId, engine);
        row.setStatus("ERROR");
        row.setLayer(CONFORMANCE);
        row.setErrorMessage(message);
        row.setDiff(null);
        row.setActual(null);
        row.setEvidenceSource(EvidenceSource.LIVE);
        return results.save(row);
    }

    /** 记录跳过：没有 golden、实现未交付、或环境不可用。{@code SKIPPED} 不算已执行证据。 */
    @Transactional
    public TestResult recordSkipped(long runId, long queryCaseId, String engine, String reason) {
        TestResult row = row(runId, queryCaseId, engine);
        row.setStatus("SKIPPED");
        row.setLayer(CONFORMANCE);
        row.setErrorMessage(reason);
        row.setDiff(null);
        row.setActual(null);
        row.setEvidenceSource(EvidenceSource.LIVE);
        return results.save(row);
    }

    private TestResult row(long runId, long queryCaseId, String engine) {
        EngineProfile profile = engines.findByName(engine).orElseThrow(() ->
                new IllegalStateException("引擎 " + engine + " 尚未注册，无法写结果。"
                        + "检查 packs/*/engines/" + engine + ".yaml 是否存在。"));
        TestResult row = results
                .findByRunIdAndQueryCaseIdAndEngineProfileId(runId, queryCaseId, profile.getId())
                .orElseGet(TestResult::new);
        row.setRunId(runId);
        row.setQueryCaseId(queryCaseId);
        row.setEngineProfileId(profile.getId());
        return row;
    }

    private String writeJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("差异序列化失败", ex);
        }
    }
}

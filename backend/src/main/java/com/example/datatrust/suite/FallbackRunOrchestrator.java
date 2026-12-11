package com.example.datatrust.suite;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 编排器缺失时的兜底实现：<b>不执行任何查询</b>，只把运行置为 {@code FAILED} 并写明原因。
 *
 * <p>为什么不是“假装成功”：成功但没有任何结果会变成虚假证据。这里选择失败，
 * 让 {@code GET /api/runs/{id}} 明确显示“编排未接入”，Gate 也会据此 BLOCK。
 *
 * <p>由 {@code OrchestratorAutoConfiguration} 在容器里不存在 {@link RunOrchestrator} 时注册；
 * M3 交付实现后自动失效，无需改代码。
 */
public class FallbackRunOrchestrator implements RunOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(FallbackRunOrchestrator.class);
    private static final Set<String> TERMINAL = Set.of("SUCCESS", "FAILED", "CANCELLED");

    private final TestRunRepository runs;
    private final ObjectMapper json;
    private final AtomicBoolean warned = new AtomicBoolean();

    public FallbackRunOrchestrator(TestRunRepository runs, ObjectMapper json) {
        this.runs = runs;
        this.json = json;
    }

    @Override
    public void submit(long runId) {
        TestRun run = runs.findById(runId).orElse(null);
        if (run == null) {
            log.warn("兜底编排器：运行 {} 不存在", runId);
            return;
        }
        if (!RunState.PENDING.name().equals(run.getStatus())) {
            return; // 幂等：已在执行或已结束
        }
        warnOnce();

        Instant now = Instant.now();
        run.setStartedAt(now);
        run.setFinishedAt(now);
        run.setStatus(RunState.FAILED.name());
        run.setSummary(summary());
        runs.save(run);
    }

    @Override
    public void cancel(long runId) {
        runs.findById(runId).ifPresent(run -> {
            if (TERMINAL.contains(run.getStatus())) {
                return;
            }
            run.setStatus(RunState.CANCELLED.name());
            run.setFinishedAt(Instant.now());
            runs.save(run);
        });
    }

    @Override
    public RunProgress progress(long runId) {
        TestRun run = runs.findById(runId).orElseThrow(() ->
                new IllegalArgumentException("运行不存在：" + runId));
        Instant updatedAt = run.getFinishedAt() != null
                ? run.getFinishedAt()
                : run.getStartedAt() != null ? run.getStartedAt() : run.getCreatedAt();
        return new RunProgress(
                run.getId(),
                RunState.valueOf(run.getStatus()),
                run.getCompletedCases(),
                run.getTotalCases(),
                updatedAt);
    }

    private void warnOnce() {
        if (warned.compareAndSet(false, true)) {
            log.warn("未找到 RunOrchestrator 实现，启用兜底编排器：运行会被标记为 FAILED，且不执行任何查询。"
                    + "M3 交付实现后本兜底自动停用。");
        }
    }

    private String summary() {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("stub", true);
        summary.put("reason", "ORCHESTRATOR_NOT_IMPLEMENTED");
        summary.put("message", "运行编排尚未接入，本次未执行任何查询，不能作为验收证据。");
        try {
            return json.writeValueAsString(summary);
        } catch (JsonProcessingException ex) {
            return "{\"stub\":true,\"reason\":\"ORCHESTRATOR_NOT_IMPLEMENTED\"}";
        }
    }
}

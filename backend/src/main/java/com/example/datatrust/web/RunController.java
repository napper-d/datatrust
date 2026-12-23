package com.example.datatrust.web;

import com.example.datatrust.suite.RunService;
import com.example.datatrust.suite.TestRun;
import com.example.datatrust.web.dto.AssertionResultView;
import com.example.datatrust.web.dto.CaseDiff;
import com.example.datatrust.web.dto.CaseRows;
import com.example.datatrust.web.dto.CreateRunRequest;
import com.example.datatrust.web.dto.RunDetail;
import com.example.datatrust.web.dto.RunResultView;
import com.example.datatrust.web.dto.RunSummary;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 运行触发与查询。触发立即返回 202，执行由 {@code RunOrchestrator} 异步完成。
 */
@Tag(name = "runs")
@RestController
@RequestMapping("/api/runs")
public class RunController {

    private final RunService runs;

    public RunController(RunService runs) {
        this.runs = runs;
    }

    @Operation(summary = "触发一次运行（202）")
    @PostMapping
    public ResponseEntity<RunSummary> create(@RequestBody(required = false) CreateRunRequest request) {
        TestRun run = runs.create(request);
        runs.submit(run.getId());
        return ResponseEntity.accepted()
                .location(URI.create("/api/runs/" + run.getId()))
                .body(runs.summary(run.getId()));
    }

    @Operation(summary = "最近的运行")
    @GetMapping
    public List<RunSummary> list(@RequestParam(defaultValue = "20") int limit) {
        return runs.recent(limit);
    }

    @Operation(summary = "运行详情：摘要 + 进度 + 结果计数")
    @GetMapping("/{id}")
    public RunDetail detail(@PathVariable long id) {
        return runs.detail(id);
    }

    @Operation(summary = "运行的全部结果")
    @GetMapping("/{id}/results")
    public List<RunResultView> results(@PathVariable long id) {
        return runs.results(id);
    }

    @Operation(summary = "查看已保存的用例数据，source 为数据库名称或 golden（当前参考文件）")
    @GetMapping("/{id}/cases/{caseId}/rows")
    public CaseRows rows(@PathVariable long id, @PathVariable String caseId,
                         @RequestParam String source,
                         @RequestParam(defaultValue = "0") int offset,
                         @RequestParam(defaultValue = "500") int limit) {
        return runs.rows(id, caseId, source, offset, limit);
    }

    @Operation(summary = "运行的跨引擎差异视图（按用例聚合）")
    @GetMapping("/{id}/diff")
    public List<CaseDiff> diff(@PathVariable long id) {
        return runs.diffs(id);
    }

    @Operation(summary = "运行的数据可靠性断言结果")
    @GetMapping("/{id}/assertions")
    public List<AssertionResultView> assertions(@PathVariable long id) {
        return runs.assertions(id);
    }

    @Operation(summary = "取消运行")
    @PostMapping("/{id}/cancel")
    public RunSummary cancel(@PathVariable long id) {
        runs.cancel(id);
        return runs.summary(id);
    }
}

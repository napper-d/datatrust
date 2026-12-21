package com.example.datatrust.web;

import com.example.datatrust.observation.ObservationService;
import com.example.datatrust.web.dto.ObservationImportResult;
import com.example.datatrust.web.dto.ObservationView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * M3 性能观测入口（契约 docs/contracts.md §7 的两条）。
 *
 * <p>{@code POST /api/observations/import} 的 body 是 bench {@code summary.csv} 原文
 * （Content-Type: text/csv 或 text/plain）；{@code GET /api/compare} 可按 runId / engine / caseId
 * 过滤，返回导入的性能观测。不在这里重跑基准，也不把观测当一致性证据。
 */
@Tag(name = "observations")
@RestController
@RequestMapping("/api")
public class ObservationController {

    private final ObservationService observations;

    public ObservationController(ObservationService observations) {
        this.observations = observations;
    }

    @Operation(summary = "导入 bench summary.csv（text/csv 原文）")
    @PostMapping("/observations/import")
    public ObservationImportResult importSummary(
            @RequestBody String csv,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) Long runId) {
        return observations.importSummaryCsv(csv, source, runId);
    }

    @Operation(summary = "性能观测对比视图（按 runId / engine / caseId 过滤）")
    @GetMapping("/compare")
    public List<ObservationView> compare(
            @RequestParam(required = false) Long runId,
            @RequestParam(required = false) String engine,
            @RequestParam(required = false) String caseId) {
        return observations.compare(runId, engine, caseId);
    }
}

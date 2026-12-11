package com.example.datatrust.web;

import com.example.datatrust.gate.AcceptanceService;
import com.example.datatrust.gate.GateService;
import com.example.datatrust.web.dto.EvaluateGateRequest;
import com.example.datatrust.web.dto.GateView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 验收 Gate。{@code POST /evaluate} 会同时同步问题台账，是 M3 运行收尾的入口。
 */
@Tag(name = "gates")
@RestController
@RequestMapping("/api/gates")
public class GateController {

    private final AcceptanceService acceptance;
    private final GateService gates;

    public GateController(AcceptanceService acceptance, GateService gates) {
        this.acceptance = acceptance;
        this.gates = gates;
    }

    @Operation(summary = "评估一次运行的 Gate（同时同步问题台账）")
    @PostMapping("/evaluate")
    public GateView evaluate(@RequestBody(required = false) EvaluateGateRequest request) {
        if (request == null || request.runId() == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "缺少 runId 字段");
        }
        return acceptance.onRunFinished(request.runId());
    }

    @Operation(summary = "读取一次运行最近一次的 Gate 结论")
    @GetMapping("/{runId}")
    public GateView latest(@PathVariable long runId) {
        return gates.latest(runId).orElseThrow(() -> new ApiException(
                ErrorCode.NOT_FOUND,
                "运行 " + runId + " 还没有 Gate 结论，请先调用 POST /api/gates/evaluate",
                Map.of("runId", runId)));
    }
}

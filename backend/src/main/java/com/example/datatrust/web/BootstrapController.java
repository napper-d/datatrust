package com.example.datatrust.web;

import com.example.datatrust.bootstrap.BootstrapService;
import com.example.datatrust.web.dto.BootstrapJobView;
import com.example.datatrust.web.dto.BootstrapPlanView;
import com.example.datatrust.web.dto.BootstrapRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 契约包的一键装载（读取 {@code packs/<id>/bootstrap.yaml}，异步执行并返回日志）。
 */
@Tag(name = "packs")
@RestController
@RequestMapping("/api/packs")
public class BootstrapController {

    private final BootstrapService bootstrap;

    public BootstrapController(BootstrapService bootstrap) {
        this.bootstrap = bootstrap;
    }

    @Operation(summary = "契约包的一键装载计划（步骤、默认数据目录、最近一次任务）")
    @GetMapping("/{id}/bootstrap")
    public BootstrapPlanView plan(@PathVariable String id) {
        return bootstrap.plan(id);
    }

    @Operation(summary = "启动一键装载（异步）；用 GET /api/packs/{id}/bootstrap/jobs/{jobId} 轮询进度与日志")
    @PostMapping("/{id}/bootstrap")
    public BootstrapJobView start(
            @PathVariable String id,
            @RequestBody(required = false) BootstrapRequest request) {
        return bootstrap.start(id, request);
    }

    @Operation(summary = "一键装载任务的状态与日志")
    @GetMapping("/{id}/bootstrap/jobs/{jobId}")
    public BootstrapJobView job(@PathVariable String id, @PathVariable String jobId) {
        return bootstrap.job(id, jobId);
    }
}

package com.example.datatrust.web;

import com.example.datatrust.report.ReportExport;
import com.example.datatrust.report.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 单次运行报告导出。{@code format} 支持 {@code json}（默认）与 {@code md}。
 */
@Tag(name = "reports")
@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @Operation(summary = "导出单次运行报告（format=json|md，默认 json）")
    @GetMapping("/{runId}")
    public ResponseEntity<String> export(
            @PathVariable long runId,
            @RequestParam(required = false) String format) {
        ReportExport report = reports.export(runId, format);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(report.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + report.filename() + "\"")
                .body(report.content());
    }
}

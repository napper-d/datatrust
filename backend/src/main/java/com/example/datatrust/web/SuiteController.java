package com.example.datatrust.web;

import com.example.datatrust.suite.SuiteImportService;
import com.example.datatrust.web.dto.QueryCaseView;
import com.example.datatrust.web.dto.SuiteImportResult;
import com.example.datatrust.web.dto.SuiteSummary;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 套件导入与查询。导入是幂等的：同一 {@code dataset + name + version} 只更新结构。
 */
@Tag(name = "suites")
@RestController
@RequestMapping("/api/suites")
public class SuiteController {

    private final SuiteImportService suites;

    public SuiteController(SuiteImportService suites) {
        this.suites = suites;
    }

    @Operation(summary = "从 packs/{packId}/suite.yaml 导入套件")
    @PostMapping("/import")
    public SuiteImportResult importPack(@RequestParam(required = false) String packId) {
        return suites.importPack(packId);
    }

    @Operation(summary = "已导入的套件列表，按导入时间倒序")
    @GetMapping
    public List<SuiteSummary> list() {
        return suites.list();
    }

    @Operation(summary = "套件里的查询契约目录")
    @GetMapping("/{id}/cases")
    public List<QueryCaseView> cases(@PathVariable long id) {
        return suites.cases(id);
    }
}

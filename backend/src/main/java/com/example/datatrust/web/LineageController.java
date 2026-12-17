package com.example.datatrust.web;

import com.example.datatrust.lineage.ImpactResult;
import com.example.datatrust.lineage.LineageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "lineage")
@RestController
public class LineageController {
    private final LineageService lineage;

    public LineageController(LineageService lineage) {
        this.lineage = lineage;
    }

    @Operation(summary = "查询节点的下游影响，例如 contract:B05 或 finding:9")
    @GetMapping("/api/lineage/{nodeId}/impact")
    public ImpactResult impact(@PathVariable String nodeId, @RequestParam(defaultValue = "6") String maxDepth) {
        int depth;
        try {
            depth = Integer.parseInt(maxDepth);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("maxDepth 必须是非负整数");
        }
        if (depth < 0) throw new IllegalArgumentException("maxDepth 必须是非负整数");
        return lineage.impact(nodeId, depth);
    }
}

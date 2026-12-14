package com.example.datatrust.web;

import com.example.datatrust.suite.PackStatusService;
import com.example.datatrust.web.dto.PackStatusView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 契约包就绪检查。只读，不写库，也不改磁盘。
 */
@Tag(name = "packs")
@RestController
@RequestMapping("/api/packs")
public class PackController {

    private final PackStatusService packs;

    public PackController(PackStatusService packs) {
        this.packs = packs;
    }

    @Operation(summary = "packs/ 下所有契约包及其文件就绪情况")
    @GetMapping
    public List<PackStatusView> list() {
        return packs.list();
    }

    @Operation(summary = "单个契约包的就绪情况")
    @GetMapping("/{id}")
    public PackStatusView one(@PathVariable String id) {
        return packs.inspect(id);
    }
}

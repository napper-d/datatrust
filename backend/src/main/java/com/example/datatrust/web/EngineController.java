package com.example.datatrust.web;

import com.example.datatrust.catalog.EngineCatalogService;
import com.example.datatrust.web.dto.EngineView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 引擎目录。只读：配置来自 {@code packs/{packId}/engines/*.yaml}，启动时自动注册。
 */
@Tag(name = "engines")
@RestController
@RequestMapping("/api/engines")
public class EngineController {

    private final EngineCatalogService engines;

    public EngineController(EngineCatalogService engines) {
        this.engines = engines;
    }

    @Operation(summary = "已注册的引擎（来自 pack，按名称排序）")
    @GetMapping
    public List<EngineView> list() {
        return engines.list();
    }
}

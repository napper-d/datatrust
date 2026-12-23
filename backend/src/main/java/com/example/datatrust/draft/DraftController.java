package com.example.datatrust.draft;

import static com.example.datatrust.draft.ContractDraft.invalid;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/packs/movie-dw/query-draft")
class DraftController {
    record Input(String requirement, List<String> engines) {}

    private final NativeCatalog catalog;
    private final DraftModel model;
    private final ObjectMapper json;

    DraftController(NativeCatalog catalog, DraftModel model, ObjectMapper json) {
        this.catalog = catalog;
        this.model = model;
        this.json = json;
    }

    @GetMapping
    Map<String,Boolean> status() {
        return Map.of("enabled", model.enabled());
    }

    @PostMapping
    ResponseEntity<byte[]> download(@RequestBody Input input) throws IOException {
        if (!model.enabled()) throw invalid("未配置 DeepSeek，仍可手动导入契约。");
        if (input.requirement()==null || input.requirement().isBlank() || input.requirement().length()>1000)
            throw invalid("请输入 1 到 1000 字的需求。");
        var targets = input.engines();
        if (targets==null || targets.isEmpty() || targets.size()>3 || targets.stream().anyMatch(Objects::isNull)
                || !Set.of("postgres","hive","neo4j").containsAll(targets)
                || new HashSet<>(targets).size()!=targets.size()) throw invalid("请选择有效的目标引擎。");

        var schemas = new LinkedHashMap<String,NativeCatalog.Schema>();
        targets.forEach(engine -> schemas.put(engine, catalog.inspect(engine)));
        var draft = model.generate(input.requirement(), schemas);
        var tables = new TreeSet<String>();
        var graph = new TreeSet<String>();
        for (String engine : targets) {
            var guard = new NativeGuard(engine, schemas.get(engine), draft.queries().get(engine));
            for (String dep : guard.check(draft.columns(),draft.keys())) {
                if (engine.equals("neo4j")) graph.add(dep.substring(dep.indexOf(':')+1));
                else tables.add(dep);
            }
        }
        draft.queries().forEach(catalog::explain);
        return ResponseEntity.ok().header("Content-Type","application/zip")
                .header("Content-Disposition","attachment; filename=movie-dw-draft.zip")
                .header("Cache-Control","no-store")
                .body(ContractDraft.export(draft, tables.isEmpty() ? graph : tables, json));
    }
}

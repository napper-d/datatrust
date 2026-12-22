package com.example.datatrust.suite;

import com.example.datatrust.config.PackLocator;
import com.example.datatrust.web.dto.PackStatusView;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 只读地检查 {@code packs/} 下每个契约包是否齐备。
 *
 * <p>导入接口只会告诉你「成功」或「缺哪个 golden」，但用户真正需要的是「我把文件放在这里，
 * 现在差什么」。这个服务把 {@code suite.yaml} 引用的每个文件都核对一遍，结果直接渲染到界面上。
 */
@Service
public class PackStatusService {

    private static final Logger log = LoggerFactory.getLogger(PackStatusService.class);
    private static final int MAX_MISSING = 12;

    private final PackLocator packs;
    private final SuiteYamlParser parser;
    private final TestSuiteRepository suites;
    private final ObjectMapper json;

    public PackStatusService(
            PackLocator packs,
            SuiteYamlParser parser,
            TestSuiteRepository suites,
            ObjectMapper json) {
        this.packs = packs;
        this.parser = parser;
        this.suites = suites;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public List<PackStatusView> list() {
        return packs.listPackIds().stream().map(this::inspect).toList();
    }

    @Transactional(readOnly = true)
    public PackStatusView inspect(String packId) {
        Path dir = packs.packDir(packId);
        String id = dir.getFileName().toString();
        List<PackStatusView.Check> checks = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        int[] missingTotal = {0};

        SuiteDefinition definition = null;
        String version = "—";
        int cases = 0;
        int implementations = 0;
        try {
            definition = parser.parse(dir.resolve("suite.yaml"));
            version = definition.version();
            cases = definition.cases().size();
            implementations = definition.implementationCount();
            checks.add(new PackStatusView.Check("suite.yaml", "OK",
                    cases + " 用例 · " + implementations + " 实现 · v" + version));
        } catch (RuntimeException ex) {
            checks.add(new PackStatusView.Check("suite.yaml", "ERROR", message(ex)));
        }

        if (definition != null) {
            int goldenTotal = 0;
            int goldenOk = 0;
            Map<String, int[]> byEngine = new LinkedHashMap<>();
            for (SuiteDefinition.CaseDef caseDef : definition.cases()) {
                goldenTotal++;
                if (exists(dir, caseDef.golden())) {
                    goldenOk++;
                } else {
                    addMissing(missing, missingTotal, caseDef.golden());
                }
                for (String variant : caseDef.goldenVariants().values()) {
                    goldenTotal++;
                    if (exists(dir, variant)) {
                        goldenOk++;
                    } else {
                        addMissing(missing, missingTotal, variant);
                    }
                }
                for (SuiteDefinition.Implementation impl : caseDef.implementations()) {
                    int[] counter = byEngine.computeIfAbsent(impl.engine(), key -> new int[2]);
                    counter[1]++;
                    if (exists(dir, impl.file())) {
                        counter[0]++;
                    } else {
                        addMissing(missing, missingTotal, impl.file());
                    }
                }
            }
            checks.add(new PackStatusView.Check("golden", goldenOk == goldenTotal ? "OK" : "MISSING",
                    goldenOk + "/" + goldenTotal + " 个 golden 文件存在"));

            int queryOk = byEngine.values().stream().mapToInt(counter -> counter[0]).sum();
            int queryTotal = byEngine.values().stream().mapToInt(counter -> counter[1]).sum();
            String breakdown = byEngine.entrySet().stream()
                    .map(entry -> entry.getKey() + " " + entry.getValue()[0] + "/" + entry.getValue()[1])
                    .collect(Collectors.joining(" · "));
            checks.add(new PackStatusView.Check("查询实现",
                    queryOk == queryTotal ? "OK" : queryOk == 0 ? "MISSING" : "PARTIAL",
                    queryOk + "/" + queryTotal + " 个查询文件存在"
                            + (breakdown.isEmpty() ? "" : "（" + breakdown + "）")));
        }

        checks.add(new PackStatusView.Check("rules.yaml",
                Files.isRegularFile(dir.resolve("rules.yaml")) ? "OK" : "MISSING",
                Files.isRegularFile(dir.resolve("rules.yaml")) ? "数据质量规则已提供" : "缺少 rules.yaml"));

        long engineFiles = countEngineFiles(dir);
        checks.add(new PackStatusView.Check("engines/*.yaml", engineFiles > 0 ? "OK" : "MISSING",
                engineFiles + " 个引擎定义"));

        boolean hasBootstrap = Files.isRegularFile(dir.resolve("bootstrap.yaml"));
        checks.add(new PackStatusView.Check("bootstrap.yaml", hasBootstrap ? "OK" : "MISSING",
                hasBootstrap ? "支持页面一键装载" : "缺少 bootstrap.yaml（可手工用脚本装载）"));

        Optional<TestSuite> imported = imported(id);
        checks.add(new PackStatusView.Check("导入状态",
                imported.isPresent() ? "OK" : "WARN",
                imported.map(suite -> "已导入为套件 #" + suite.getId() + " · v" + suite.getVersion())
                        .orElse("尚未导入，点「导入」即可")));

        return new PackStatusView(
                id,
                packs.packsRoot().resolve(id).toString(),
                version,
                cases,
                implementations,
                imported.isPresent(),
                imported.map(TestSuite::getId).orElse(null),
                List.copyOf(checks),
                List.copyOf(missing),
                missingTotal[0]);
    }

    /** 已导入的套件按 {@code definition.source} 认领 pack，避免靠名字猜。 */
    private Optional<TestSuite> imported(String packId) {
        String source = "packs/" + packId;
        for (TestSuite suite : suites.findAll()) {
            if (source.equals(readJson(suite.getDefinition()).path("source").asText(""))) {
                return Optional.of(suite);
            }
        }
        return Optional.empty();
    }

    private long countEngineFiles(Path dir) {
        Path engines = dir.resolve("engines");
        if (!Files.isDirectory(engines)) {
            return 0;
        }
        try (var stream = Files.list(engines)) {
            return stream.filter(file -> file.getFileName().toString().endsWith(".yaml")).count();
        } catch (IOException ex) {
            return 0;
        }
    }

    private static void addMissing(List<String> missing, int[] total, String relative) {
        if (relative == null || relative.isBlank()) {
            return;
        }
        total[0]++;
        if (missing.size() < MAX_MISSING && !missing.contains(relative)) {
            missing.add(relative);
        }
    }

    private static boolean exists(Path dir, String relative) {
        if (relative == null || relative.isBlank()) {
            return false;
        }
        Path resolved = dir.resolve(relative).normalize();
        return resolved.startsWith(dir) && Files.isRegularFile(resolved);
    }

    private static String message(RuntimeException ex) {
        return ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
    }

    private JsonNode readJson(String raw) {
        try {
            return raw == null || raw.isBlank() ? json.nullNode() : json.readTree(raw);
        } catch (IOException ex) {
            log.debug("套件快照不是合法 JSON，按空处理", ex);
            return json.nullNode();
        }
    }
}

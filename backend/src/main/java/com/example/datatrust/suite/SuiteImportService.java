package com.example.datatrust.suite;

import com.example.datatrust.catalog.Dataset;
import com.example.datatrust.catalog.DatasetRepository;
import com.example.datatrust.config.PackLocator;
import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import com.example.datatrust.web.dto.QueryCaseView;
import com.example.datatrust.web.dto.SuiteImportResult;
import com.example.datatrust.web.dto.SuiteSummary;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 把 {@code packs/{packId}/suite.yaml} 导入元数据库。
 *
 * <p>幂等规则：同一 {@code dataset + name + version} 视为同一个套件，重复导入只更新结构；
 * 版本变化会新建一行，历史运行仍指向旧版本。
 */
@Service
public class SuiteImportService {

    private final SuiteYamlParser parser;
    private final PackLocator packs;
    private final DatasetRepository datasets;
    private final TestSuiteRepository suites;
    private final QueryCaseRepository cases;
    private final ObjectMapper json;

    public SuiteImportService(
            SuiteYamlParser parser,
            PackLocator packs,
            DatasetRepository datasets,
            TestSuiteRepository suites,
            QueryCaseRepository cases,
            ObjectMapper json) {
        this.parser = parser;
        this.packs = packs;
        this.datasets = datasets;
        this.suites = suites;
        this.cases = cases;
        this.json = json;
    }

    @Transactional
    public SuiteImportResult importPack(String packId) {
        Path dir = packs.packDir(packId);
        // 用解析后的目录名回填 packId：请求里没带 packId 时入参是 null，
        // 直接拼 "packs/" + null 会把 "packs/null" 写进快照，读侧就再也找不到 pack 了。
        String resolvedPackId = dir.getFileName().toString();
        SuiteDefinition definition = parser.parse(dir.resolve("suite.yaml"));
        requireGolden(dir, definition);

        Dataset dataset = datasets.findByName(definition.dataset()).orElseGet(() -> {
            Dataset created = new Dataset();
            created.setName(definition.dataset());
            created.setVersion(definition.version());
            created.setManifest(writeJson(Map.of("source", "packs/" + resolvedPackId)));
            return datasets.save(created);
        });

        TestSuite suite = suites
                .findByDatasetIdAndNameAndVersion(dataset.getId(), definition.id(), definition.version())
                .orElse(null);
        boolean created = suite == null;
        if (created) {
            suite = new TestSuite();
            suite.setDatasetId(dataset.getId());
            suite.setName(definition.id());
            suite.setVersion(definition.version());
        }
        suite.setDefinition(writeJson(suiteDefinition(resolvedPackId, definition)));
        suite = suites.save(suite);

        for (SuiteDefinition.CaseDef caseDef : definition.cases()) {
            QueryCase entity = cases.findBySuiteIdAndQueryId(suite.getId(), caseDef.queryId())
                    .orElseGet(QueryCase::new);
            entity.setSuiteId(suite.getId());
            entity.setQueryId(caseDef.queryId());
            entity.setTitle(caseDef.title());
            entity.setTier(caseDef.tier());
            entity.setSeverity(caseDef.severity());
            entity.setDefinition(writeJson(caseDefinition(caseDef)));
            cases.save(entity);
        }

        return new SuiteImportResult(
                suite.getId(),
                suite.getName(),
                suite.getVersion(),
                dataset.getId(),
                definition.cases().size(),
                definition.implementationCount(),
                created);
    }

    @Transactional(readOnly = true)
    public List<SuiteSummary> list() {
        return suites.findAll(Sort.by(Sort.Direction.DESC, "createdAt")).stream()
                .map(this::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public TestSuite require(long suiteId) {
        return suites.findById(suiteId).orElseThrow(() ->
                new ApiException(ErrorCode.NOT_FOUND, "套件不存在：" + suiteId, Map.of("suiteId", suiteId)));
    }

    @Transactional(readOnly = true)
    public List<QueryCaseView> cases(long suiteId) {
        require(suiteId);
        return cases.findBySuiteIdOrderByQueryIdAsc(suiteId).stream()
                .map(this::toCaseView)
                .toList();
    }

    private QueryCaseView toCaseView(QueryCase entity) {
        JsonNode definition = readJson(entity.getDefinition());
        List<String> engines = new ArrayList<>();
        definition.path("implementations").forEach(node -> engines.add(node.path("engine").asText()));
        List<String> owners = new ArrayList<>();
        definition.path("owners").forEach(node -> owners.add(node.asText()));
        List<String> output = new ArrayList<>();
        definition.path("output").forEach(node -> output.add(node.asText()));
        List<String> tables = new ArrayList<>();
        definition.path("tables").forEach(node -> tables.add(node.asText()));
        return new QueryCaseView(
                entity.getId(),
                entity.getQueryId(),
                entity.getTitle(),
                entity.getTier(),
                entity.getSeverity(),
                engines,
                owners,
                output,
                definition.path("golden").asText(null),
                engines.size(),
                definition.path("params"),
                tables);
    }

    private SuiteSummary toSummary(TestSuite suite) {
        JsonNode definition = readJson(suite.getDefinition());
        String datasetName = datasets.findById(suite.getDatasetId())
                .map(Dataset::getName)
                .orElse("unknown");
        return new SuiteSummary(
                suite.getId(),
                suite.getName(),
                suite.getVersion(),
                datasetName,
                definition.path("caseCount").asInt(0),
                definition.path("implementationCount").asInt(0),
                suite.getCreatedAt());
    }

    private void requireGolden(Path packDir, SuiteDefinition definition) {
        for (SuiteDefinition.CaseDef caseDef : definition.cases()) {
            requireFile(packDir, caseDef.queryId(), caseDef.golden());
            caseDef.goldenVariants().forEach((variant, path) ->
                    requireFile(packDir, caseDef.queryId() + "." + variant, path));
        }
    }

    private void requireFile(Path packDir, String label, String relative) {
        Path resolved = packDir.resolve(relative).normalize();
        if (!Files.isRegularFile(resolved)) {
            throw new MissingGoldenException(label, resolved.toString());
        }
    }

    private Map<String, Object> suiteDefinition(String packId, SuiteDefinition definition) {
        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("tolerance", definition.defaults().tolerance());
        defaults.put("severity", definition.defaults().severity());
        defaults.put("timeoutMs", definition.defaults().timeoutMs());
        defaults.put("maxRows", definition.defaults().maxRows());

        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("source", "packs/" + packId);
        snapshot.put("dataset", definition.dataset());
        snapshot.put("description", definition.description());
        snapshot.put("defaults", defaults);
        snapshot.put("caseCount", definition.cases().size());
        snapshot.put("implementationCount", definition.implementationCount());
        return snapshot;
    }

    private Map<String, Object> caseDefinition(SuiteDefinition.CaseDef caseDef) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("owners", caseDef.owners());
        snapshot.put("params", caseDef.params());
        snapshot.put("tables", caseDef.tables());
        snapshot.put("output", caseDef.output());
        snapshot.put("key", caseDef.key());
        snapshot.put("golden", caseDef.golden());
        snapshot.put("goldenVariants", caseDef.goldenVariants());
        snapshot.put("implementations", caseDef.implementations());
        return snapshot;
    }

    private String writeJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("套件定义序列化失败", ex);
        }
    }

    private JsonNode readJson(String raw) {
        try {
            return raw == null || raw.isBlank() ? json.nullNode() : json.readTree(raw);
        } catch (JsonProcessingException ex) {
            return json.nullNode();
        }
    }
}

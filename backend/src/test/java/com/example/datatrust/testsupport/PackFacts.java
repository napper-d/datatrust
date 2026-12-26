package com.example.datatrust.testsupport;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 直接读取 pack 原始 YAML 得到的元数据事实，供测试作为期望值。
 *
 * <p>刻意不使用生产解析器 {@code SuiteYamlParser} / {@code RulePackLoader}：
 * 若解析器读错配置，测试的期望值不应跟着一起错。测试只断言
 * “平台行为 == 配置声明”，因此 pack 增删用例、实现或规则时测试无需改数字。
 */
public final class PackFacts {

    public static final Path MOVIE_DW_PACK = Path.of("../packs/movie-dw");

    private static final PackFacts MOVIE_DW = new PackFacts(MOVIE_DW_PACK);

    private final Path packDir;
    private final JsonNode suite;
    private final List<CaseFact> cases;
    private final Map<String, CaseFact> casesById;
    private final List<String> engines;
    private final List<String> ruleIds;
    private final List<String> ruleTypes;
    private final Map<String, Long> ruleTypeCounts;

    public static PackFacts movieDw() {
        return MOVIE_DW;
    }

    public PackFacts(Path packDir) {
        this.packDir = packDir.toAbsolutePath().normalize();
        JsonNode suiteRoot = readYaml(this.packDir.resolve("suite.yaml"));
        this.suite = suiteRoot.required("suite");

        List<CaseFact> parsed = new ArrayList<>();
        for (JsonNode node : suite.required("cases")) {
            List<String> implEngines = new ArrayList<>();
            for (JsonNode impl : node.path("implementations")) {
                if (impl.hasNonNull("engine")) {
                    implEngines.add(impl.get("engine").asText());
                }
            }
            parsed.add(new CaseFact(
                    node.required("queryId").asText(),
                    List.copyOf(implEngines),
                    textList(node, "tables"),
                    textList(node, "output"),
                    textList(node, "key"),
                    node.path("golden").asText(null),
                    variantKeys(node),
                    node.path("params")));
        }
        this.cases = List.copyOf(parsed);
        Map<String, CaseFact> byId = new LinkedHashMap<>();
        for (CaseFact fact : this.cases) {
            byId.put(fact.queryId(), fact);
        }
        this.casesById = Map.copyOf(byId);

        // 与覆盖矩阵一致：按 queryId 升序、每个用例内按 implementations 声明顺序去重。
        LinkedHashSet<String> declaredEngines = new LinkedHashSet<>();
        this.cases.stream()
                .sorted(Comparator.comparing(CaseFact::queryId))
                .forEach(fact -> declaredEngines.addAll(fact.engines()));
        this.engines = List.copyOf(declaredEngines);

        JsonNode rulesRoot = readYaml(this.packDir.resolve("rules.yaml"));
        List<String> ids = new ArrayList<>();
        List<String> types = new ArrayList<>();
        Map<String, Long> typeCounts = new LinkedHashMap<>();
        for (JsonNode rule : rulesRoot.path("rules")) {
            ids.add(rule.required("id").asText());
            String type = rule.required("type").asText();
            types.add(type);
            typeCounts.merge(type, 1L, Long::sum);
        }
        this.ruleIds = List.copyOf(ids);
        this.ruleTypes = List.copyOf(types);
        this.ruleTypeCounts = Map.copyOf(typeCounts);
    }

    public Path packDir() {
        return packDir;
    }

    public String id() {
        return suite.required("id").asText();
    }

    public String dataset() {
        return suite.required("dataset").asText();
    }

    public String version() {
        return suite.required("version").asText();
    }

    public double defaultTolerance() {
        return suite.path("defaults").path("tolerance").asDouble();
    }

    public String defaultSeverity() {
        return suite.path("defaults").path("severity").asText();
    }

    public int defaultTimeoutMs() {
        return suite.path("defaults").path("timeoutMs").asInt();
    }

    public int defaultMaxRows() {
        return suite.path("defaults").path("maxRows").asInt();
    }

    public List<CaseFact> cases() {
        return cases;
    }

    public List<String> caseIds() {
        return cases.stream().map(CaseFact::queryId).toList();
    }

    public int caseCount() {
        return cases.size();
    }

    /** 配置中声明的实现总数，即所有用例 {@code implementations} 条目数之和。 */
    public int implementationCount() {
        return cases.stream().mapToInt(fact -> fact.engines().size()).sum();
    }

    /** 配置中出现过的引擎，按首次声明顺序去重。 */
    public List<String> engines() {
        return engines;
    }

    public int engineCount() {
        return engines.size();
    }

    public int engineCount(String engine) {
        return (int) cases.stream().flatMap(fact -> fact.engines().stream())
                .filter(engine::equals).count();
    }

    public List<String> enginesOf(String queryId) {
        return caseOf(queryId).engines();
    }

    public boolean declares(String queryId, String engine) {
        return caseOf(queryId).engines().contains(engine);
    }

    public List<String> tablesOf(String queryId) {
        return caseOf(queryId).tables();
    }

    public List<String> outputOf(String queryId) {
        return caseOf(queryId).output();
    }

    public List<String> keyOf(String queryId) {
        return caseOf(queryId).key();
    }

    public JsonNode param(String queryId, String name) {
        return caseOf(queryId).params().path(name);
    }

    public List<String> goldenVariantKeys(String queryId) {
        return caseOf(queryId).goldenVariantKeys();
    }

    public List<String> casesUsingTable(String table) {
        return cases.stream()
                .filter(fact -> fact.tables().contains(table))
                .map(CaseFact::queryId)
                .toList();
    }

    public int ruleCount() {
        return ruleIds.size();
    }

    public List<String> ruleIds() {
        return ruleIds;
    }

    public List<String> ruleTypes() {
        return ruleTypes;
    }

    /** 按规则类型名（如 {@code UNIQUENESS}）统计条数。 */
    public Map<String, Long> ruleTypeCounts() {
        return ruleTypeCounts;
    }

    private CaseFact caseOf(String queryId) {
        CaseFact fact = casesById.get(queryId);
        if (fact == null) {
            throw new IllegalArgumentException("suite.yaml 未声明用例 " + queryId);
        }
        return fact;
    }

    private static List<String> textList(JsonNode node, String field) {
        List<String> values = new ArrayList<>();
        for (JsonNode item : node.path(field)) {
            values.add(item.asText());
        }
        return List.copyOf(values);
    }

    private static List<String> variantKeys(JsonNode node) {
        List<String> keys = new ArrayList<>();
        node.path("goldenVariants").fieldNames().forEachRemaining(keys::add);
        return List.copyOf(keys);
    }

    private static JsonNode readYaml(Path file) {
        try {
            return new ObjectMapper(new YAMLFactory()).readTree(file.toFile());
        } catch (IOException e) {
            throw new UncheckedIOException("无法读取 pack 元数据：" + file, e);
        }
    }

    public record CaseFact(
            String queryId,
            List<String> engines,
            List<String> tables,
            List<String> output,
            List<String> key,
            String golden,
            List<String> goldenVariantKeys,
            JsonNode params) {
    }
}

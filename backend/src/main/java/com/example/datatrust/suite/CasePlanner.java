package com.example.datatrust.suite;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.compare.CompareOptions;
import com.example.datatrust.compare.NullPolicy;
import com.example.datatrust.config.PackLocator;
import com.example.datatrust.executor.spi.QueryRequest;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 把「用例 × 引擎」组装成 {@link CasePlan}。
 *
 * <p>数据来源：{@code query_case.definition}（实现清单、参数、golden 路径）、
 * {@code test_suite.definition}（默认容差）、pack 目录里的查询正文与 golden 文件、
 * {@code engine_profile.config}（该引擎的超时与行数上限）。
 *
 * <p>缺文件、golden 与输出列不一致等属于可预期问题，抛 {@link CasePlanningException}，
 * 由编排层记 {@code ERROR}。
 */
@Service
public class CasePlanner {

    private static final Logger log = LoggerFactory.getLogger(CasePlanner.class);
    private static final int DEFAULT_TIMEOUT_MS = 60_000;
    private static final int DEFAULT_MAX_ROWS = 10_000;

    private final PackLocator packs;
    private final EngineProfileRepository engines;
    private final ObjectMapper json;

    public CasePlanner(PackLocator packs, EngineProfileRepository engines, ObjectMapper json) {
        this.packs = packs;
        this.engines = engines;
        this.json = json;
    }

    public CasePlan plan(TestSuite suite, QueryCase queryCase, String engine) {
        String normalizedEngine = normalizeEngine(engine);
        Path packDir = packDir(suite);

        JsonNode definition = readJson(queryCase.getDefinition(), "用例 " + queryCase.getQueryId());
        JsonNode implementation = findImplementation(definition, queryCase.getQueryId(), normalizedEngine);
        EngineProfile profile = engines.findByName(normalizedEngine)
                .filter(EngineProfile::isEnabled)
                .orElseThrow(() -> new CasePlanningException("引擎 " + normalizedEngine
                        + " 未注册或已禁用：检查 packs/*/engines/" + normalizedEngine + ".yaml 是否已导入"));
        String engineType = normalizeType(profile.getType(), normalizedEngine);
        String language = language(implementation, profile, normalizedEngine);

        String relativeFile = implementation.path("file").asText("");
        if (relativeFile.isBlank()) {
            throw new CasePlanningException("用例 " + queryCase.getQueryId() + " 的 " + normalizedEngine
                    + " 实现缺少 file 字段");
        }
        String body = readQueryFile(packDir, queryCase.getQueryId(), normalizedEngine, relativeFile);

        GoldenCase golden = readGolden(packDir, queryCase, definition);
        verifyOutputColumns(queryCase, definition, golden);

        Map<String, Object> params = toMap(definition.path("params"));
        EngineLimits limits = limits(profile, suite, normalizedEngine);

        QueryRequest request = new QueryRequest(
                queryCase.getQueryId(),
                normalizedEngine,
                language,
                body,
                params,
                limits.timeoutMs(),
                limits.maxRows());

        CompareOptions options = comparisonOptions(suite);
        return new CasePlan(queryCase.getId(), queryCase.getQueryId(), normalizedEngine, engineType,
                request, golden, options);
    }

    List<String> keyColumns(QueryCase queryCase) {
        return toList(readJson(queryCase.getDefinition(), "用例 " + queryCase.getQueryId()).path("key"));
    }

    /** 读取用例的 golden。差异视图复用，避免它自己再解析一遍路径。 */
    public GoldenCase golden(TestSuite suite, QueryCase queryCase) {
        JsonNode definition = readJson(queryCase.getDefinition(), "用例 " + queryCase.getQueryId());
        return readGolden(packDir(suite), queryCase, definition);
    }

    /** 该用例声明了哪些引擎实现。 */
    public List<String> implementations(QueryCase queryCase) {
        JsonNode definition = readJson(queryCase.getDefinition(), "用例 " + queryCase.getQueryId());
        java.util.List<String> result = new java.util.ArrayList<>();
        for (JsonNode node : definition.path("implementations")) {
            String engine = node.path("engine").asText("");
            if (!engine.isBlank()) {
                result.add(engine.toLowerCase(Locale.ROOT));
            }
        }
        return List.copyOf(result);
    }

    // ------------------------------------------------------------------
    // pack 与文件
    // ------------------------------------------------------------------

    /** 从套件快照的 {@code source}（形如 {@code packs/movie-dw}）恢复 packId。 */
    private Path packDir(TestSuite suite) {
        JsonNode definition = readJson(suite.getDefinition(), "套件 " + suite.getName());
        String source = definition.path("source").asText("");
        String packId = null;
        if (source.startsWith("packs/")) {
            String candidate = source.substring("packs/".length()).trim();
            // 早期导入没带 packId，快照里是 "packs/null"；交给 PackLocator 按目录现状决定。
            if (!candidate.isEmpty() && !"null".equals(candidate)) {
                packId = candidate;
            }
        }
        return packs.packDir(packId);
    }

    private String readQueryFile(Path packDir, String caseId, String engine, String relativeFile) {
        Path file = packDir.resolve(relativeFile).normalize();
        if (!file.startsWith(packDir)) {
            throw new CasePlanningException("用例 " + caseId + " 的 " + engine + " 实现路径越界：" + relativeFile);
        }
        if (!Files.isRegularFile(file)) {
            throw new CasePlanningException("查询实现文件不存在：" + relativeFile + "（用例 " + caseId
                    + " / 引擎 " + engine + "）");
        }
        try {
            return Files.readString(file);
        } catch (IOException ex) {
            throw new CasePlanningException("读取查询实现失败：" + relativeFile, ex);
        }
    }

    private GoldenCase readGolden(Path packDir, QueryCase queryCase, JsonNode definition) {
        String relative = definition.path("golden").asText("");
        if (relative.isBlank()) {
            throw new CasePlanningException("用例 " + queryCase.getQueryId() + " 未声明 golden");
        }
        Path file = packDir.resolve(relative).normalize();
        if (!file.startsWith(packDir)) {
            throw new CasePlanningException("golden 路径越界：" + relative);
        }
        if (!Files.isRegularFile(file)) {
            throw new CasePlanningException("golden 文件不存在：" + relative);
        }
        try {
            GoldenCase golden = json.readValue(file.toFile(), GoldenCase.class);
            if (golden.columns().isEmpty()) {
                throw new CasePlanningException("golden 没有列定义：" + relative);
            }
            if (golden.caseId() != null && !golden.caseId().equalsIgnoreCase(queryCase.getQueryId())) {
                throw new CasePlanningException("golden 的 caseId（" + golden.caseId()
                        + "）与用例 " + queryCase.getQueryId() + " 不一致：" + relative);
            }
            if (golden.rowCount() != null && golden.rowCount() != golden.actualRowCount()) {
                log.warn("golden {} 声明 {} 行，实际 {} 行，以实际为准",
                        relative, golden.rowCount(), golden.actualRowCount());
            }
            return golden;
        } catch (IOException ex) {
            throw new CasePlanningException("解析 golden 失败：" + relative, ex);
        }
    }

    private void verifyOutputColumns(QueryCase queryCase, JsonNode definition, GoldenCase golden) {
        List<String> output = toList(definition.path("output"));
        if (output.isEmpty()) {
            return;
        }
        if (!output.equals(golden.columns())) {
            throw new CasePlanningException("用例 " + queryCase.getQueryId()
                    + " 的 output " + output + " 与 golden 列 " + golden.columns() + " 不一致");
        }
    }

    private JsonNode findImplementation(JsonNode definition, String caseId, String engine) {
        for (JsonNode node : definition.path("implementations")) {
            if (engine.equalsIgnoreCase(node.path("engine").asText())) {
                return node;
            }
        }
        throw new CasePlanningException("用例 " + caseId + " 没有声明 " + engine + " 实现");
    }

    // ------------------------------------------------------------------
    // 取值
    // ------------------------------------------------------------------

    private EngineLimits limits(EngineProfile profile, TestSuite suite, String engine) {
        JsonNode defaults = readJson(suite.getDefinition(), "套件 " + suite.getName()).path("defaults");
        int timeoutMs = defaults.path("timeoutMs").asInt(DEFAULT_TIMEOUT_MS);
        int maxRows = defaults.path("maxRows").asInt(DEFAULT_MAX_ROWS);

        JsonNode config = readJson(profile.getConfig(), "引擎 " + engine);
        if (config.path("timeoutMs").isNumber()) {
            timeoutMs = config.path("timeoutMs").asInt(timeoutMs);
        }
        if (config.path("maxRows").isNumber()) {
            maxRows = config.path("maxRows").asInt(maxRows);
        }
        return new EngineLimits(timeoutMs > 0 ? timeoutMs : DEFAULT_TIMEOUT_MS,
                maxRows > 0 ? maxRows : DEFAULT_MAX_ROWS);
    }

    private CompareOptions comparisonOptions(TestSuite suite) {
        JsonNode defaults = readJson(suite.getDefinition(), "套件 " + suite.getName()).path("defaults");
        double tolerance = defaults.path("tolerance").asDouble(1e-6);
        return new CompareOptions(tolerance >= 0 ? tolerance : 1e-6,
                defaults.path("ignoreRowOrder").asBoolean(true),
                defaults.path("mapByColumnName").asBoolean(true), NullPolicy.NULL_EQUALS_NULL);
    }

    private static String language(JsonNode implementation, EngineProfile profile, String engine) {
        String profileLanguage = profile.getLanguage() == null
                ? ""
                : profile.getLanguage().trim().toUpperCase(Locale.ROOT);
        if (profileLanguage.isBlank()) {
            throw new CasePlanningException("引擎 " + engine + " 的 language 为空");
        }
        String declared = implementation.path("language").asText("").trim();
        if (!declared.isBlank() && !declared.equalsIgnoreCase(profileLanguage)) {
            throw new CasePlanningException("引擎 " + engine + " 的 language 声明不一致：suite.yaml="
                    + declared + "，engine.yaml=" + profileLanguage);
        }
        return profileLanguage;
    }

    private static String normalizeEngine(String engine) {
        if (engine == null || engine.isBlank()) {
            throw new CasePlanningException("引擎名不能为空");
        }
        return engine.trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizeType(String type, String engine) {
        if (type == null || type.isBlank()) {
            throw new CasePlanningException("引擎 " + engine + " 的 type 为空");
        }
        return type.trim().toUpperCase(Locale.ROOT);
    }

    private Map<String, Object> toMap(JsonNode node) {
        if (node == null || !node.isObject()) {
            return Map.of();
        }
        // QueryRequest 负责只读复制；Map.copyOf 会拒绝合法的空筛选参数。
        return json.convertValue(node, new TypeReference<LinkedHashMap<String, Object>>() { });
    }

    private List<String> toList(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        return json.convertValue(node, new TypeReference<List<String>>() { });
    }

    private JsonNode readJson(String raw, String label) {
        if (raw == null || raw.isBlank()) {
            throw new CasePlanningException(label + " 的定义为空");
        }
        try {
            return json.readTree(raw);
        } catch (IOException ex) {
            throw new CasePlanningException(label + " 的定义不是合法 JSON", ex);
        }
    }

    private record EngineLimits(int timeoutMs, int maxRows) {
    }
}

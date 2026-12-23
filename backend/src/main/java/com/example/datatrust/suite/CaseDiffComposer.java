package com.example.datatrust.suite;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.compare.ValueEquality;
import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import com.example.datatrust.web.dto.CaseRows;
import com.example.datatrust.web.dto.CaseDiff;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 把一次运行里同一用例的 golden 与各引擎结果拼成并排视图。
 *
 * <p>为什么需要它：{@code test_result} 是一行一个「用例 × 引擎」，而人要看的是同一行数据在
 * 三个引擎里是否相同。这个类按 {@code suite.yaml} 的 {@code key} 列把行对齐，输出
 * {@code {summary, rows[]}}，形状见 {@code docs/contracts.md} §9.1。
 *
 * <p>相等判断统一走 {@link ValueEquality}，与比较引擎同一份规则，不会出现
 * 「Gate 说 PASS、差异页说 MISMATCH」。
 *
 * <p>只做只读组装，不写库：{@code actual} 行在结果写入时就已落盘。
 */
@Service
public class CaseDiffComposer {

    private static final Logger log = LoggerFactory.getLogger(CaseDiffComposer.class);
    private static final int MAX_ROWS = 10;
    private static final Set<String> COMPARABLE = Set.of("PASS", "FAIL");

    private final TestSuiteRepository suites;
    private final QueryCaseRepository cases;
    private final TestResultRepository results;
    private final EngineProfileRepository engines;
    private final CasePlanner planner;
    private final ObjectMapper json;

    public CaseDiffComposer(
            TestSuiteRepository suites,
            QueryCaseRepository cases,
            TestResultRepository results,
            EngineProfileRepository engines,
            CasePlanner planner,
            ObjectMapper json) {
        this.suites = suites;
        this.cases = cases;
        this.results = results;
        this.engines = engines;
        this.planner = planner;
        this.json = json;
    }

    /** 一次运行里所有值得展示的差异；全部通过的用例不返回。 */
    public List<CaseDiff> composeAll(TestRun run) {
        TestSuite suite = suites.findById(run.getSuiteId()).orElse(null);
        if (suite == null) {
            return List.of();
        }
        Map<Long, String> engineNames = engines.findAll().stream()
                .collect(Collectors.toMap(EngineProfile::getId, EngineProfile::getName, (a, b) -> a));
        Map<Long, List<TestResult>> byCase = results.findByRunIdOrderByIdAsc(run.getId()).stream()
                .collect(Collectors.groupingBy(TestResult::getQueryCaseId, LinkedHashMap::new, Collectors.toList()));

        List<CaseDiff> diffs = new ArrayList<>();
        for (QueryCase queryCase : cases.findBySuiteIdOrderByQueryIdAsc(suite.getId())) {
            List<TestResult> rows = byCase.getOrDefault(queryCase.getId(), List.of());
            if (rows.isEmpty()) {
                continue;
            }
            try {
                compose(suite, queryCase, rows, engineNames).ifPresent(diffs::add);
            } catch (RuntimeException ex) {
                log.warn("组装用例 {} 的差异失败，跳过", queryCase.getQueryId(), ex);
            }
        }
        return List.copyOf(diffs);
    }

    /** 只读浏览，不运行查询。source 只能是参考文件或这次运行已记录的引擎。 */
    public CaseRows rows(TestRun run, String caseId, String source, int offset, int limit) {
        if (offset < 0 || limit < 1 || limit > 500) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "offset 不能为负，limit 应在 1 到 500 之间");
        }
        QueryCase query = cases.findBySuiteIdAndQueryId(run.getSuiteId(), caseId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "该运行所属套件没有此用例"));
        if ("golden".equals(source)) {
            TestSuite suite = suites.findById(run.getSuiteId())
                    .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "未找到套件"));
            try {
                GoldenCase ref = planner.golden(suite, query);
                return page(caseId, source, ref.goldenVersion(), ref.columns(), ref.rows(), offset, limit, false);
            } catch (CasePlanningException ex) {
                throw new ApiException(ErrorCode.NOT_FOUND, "当前数据包的参考答案不可用");
            }
        }
        TestResult result = engines.findByName(source)
                .flatMap(engine -> results.findByRunIdAndQueryCaseIdAndEngineProfileId(
                        run.getId(), query.getId(), engine.getId()))
                .filter(row -> row.getActual() != null && COMPARABLE.contains(row.getStatus()))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "该数据库没有保存可展示的结果"));
        // CaseRunner 写入时已对齐到用例的输出列。实际行不能用参考答案填充。
        List<String> columns = toList(readJson(query.getDefinition()).path("output"));
        List<List<Object>> actual = readRows(result.getActual());
        if (columns.isEmpty() || actual.stream().anyMatch(row -> row.size() != columns.size())) {
            throw new ApiException(ErrorCode.STATE_CONFLICT, "当前输出列与保存的结果不匹配");
        }
        return page(caseId, source, result.getGoldenVersion(), columns, actual, offset, limit, result.isTruncated());
    }

    private static CaseRows page(String caseId, String source, String version, List<String> columns,
                                 List<List<Object>> data, int offset, int limit, boolean truncated) {
        int start = Math.min(offset, data.size());
        int end = start + Math.min(limit, data.size() - start);
        return new CaseRows(caseId, source, version, columns, data.subList(start, end), data.size(), start, truncated);
    }

    private Optional<CaseDiff> compose(
            TestSuite suite, QueryCase queryCase, List<TestResult> rows, Map<Long, String> engineNames) {
        JsonNode definition = readJson(queryCase.getDefinition());
        double tolerance = readJson(suite.getDefinition()).path("defaults").path("tolerance").asDouble(1e-6);
        GoldenCase golden = planner.golden(suite, queryCase);
        List<String> columns = golden.columns();
        List<String> keyColumns = toList(definition.path("key"));

        Map<String, List<Object>> goldenRows = index(golden.rows(), columns, keyColumns);
        Map<String, Map<String, List<Object>>> engineRows = new LinkedHashMap<>();
        Map<String, String> unavailable = new LinkedHashMap<>();
        for (TestResult row : rows) {
            String engine = engineNames.getOrDefault(row.getEngineProfileId(), "?");
            if (!COMPARABLE.contains(row.getStatus()) || row.getActual() == null) {
                unavailable.put(engine, row.getErrorMessage() == null ? row.getStatus() : row.getErrorMessage());
                continue;
            }
            engineRows.put(engine, index(readRows(row.getActual()), columns, keyColumns));
        }

        Set<String> keys = new LinkedHashSet<>(goldenRows.keySet());
        engineRows.values().forEach(rowsByKey -> keys.addAll(rowsByKey.keySet()));

        List<Map<String, Object>> diffRows = new ArrayList<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("matched", 0);
        counts.put("missing", 0);
        counts.put("extra", 0);
        counts.put("mismatch", 0);
        int total = 0;

        for (String key : keys) {
            List<Object> expected = goldenRows.get(key);
            boolean goldenHasRow = expected != null;
            boolean someEngineLacksRow = false;
            boolean someCellDiffers = false;

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("key", key);
            if (expected != null) {
                // 行标识列提到顶层，差异页据此渲染「这一行是谁」，不必知道具体是哪张表。
                for (String column : keyColumns) {
                    hoist(row, columns, expected, column);
                }
                hoist(row, columns, expected, "title");
                hoist(row, columns, expected, "year");
            }

            Map<String, Object> goldenCells = cells(columns, expected);
            if (goldenCells != null) {
                row.put("golden", goldenCells);
            }

            for (Map.Entry<String, Map<String, List<Object>>> entry : engineRows.entrySet()) {
                List<Object> actual = entry.getValue().get(key);
                if (actual == null) {
                    someEngineLacksRow = true;
                    row.put(entry.getKey(), null);
                    continue;
                }
                row.put(entry.getKey(), cells(columns, actual));
                if (expected != null && differs(columns, expected, actual, tolerance)) {
                    someCellDiffers = true;
                }
            }

            String status;
            if (!goldenHasRow) {
                status = "EXTRA";
            } else if (someEngineLacksRow) {
                status = "MISSING";
            } else if (someCellDiffers) {
                status = "MISMATCH";
            } else {
                status = "MATCH";
            }
            row.put("status", status);
            counts.merge("MATCH".equals(status) ? "matched" : status.toLowerCase(Locale.ROOT), 1, Integer::sum);
            total++;
            if (!"MATCH".equals(status) && diffRows.size() < MAX_ROWS) {
                diffRows.add(row);
            }
        }

        if (diffRows.isEmpty()) {
            return Optional.empty();
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("matched", counts.get("matched"));
        summary.put("missing", counts.get("missing"));
        summary.put("extra", counts.get("extra"));
        summary.put("mismatch", counts.get("mismatch"));
        summary.put("total", total);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("caseId", queryCase.getQueryId());
        payload.put("goldenVersion", golden.goldenVersion());
        payload.put("columns", columns);
        payload.put("key", keyColumns);
        payload.put("summary", summary);
        payload.put("rows", diffRows);
        if (!unavailable.isEmpty()) {
            payload.put("unavailable", unavailable);
        }
        return Optional.of(new CaseDiff(queryCase.getQueryId(), queryCase.getTitle(), json.valueToTree(payload)));
    }

    // ------------------------------------------------------------------

    /** key → 行。没有 key 列时整份结果视为一行，多行则按位置编号。 */
    private static Map<String, List<Object>> index(List<List<Object>> rows, List<String> columns, List<String> keyColumns) {
        Map<String, List<Object>> indexed = new LinkedHashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            List<Object> row = rows.get(i);
            String key = keyColumns.isEmpty() ? (rows.size() == 1 ? "" : "#" + i)
                    : ValueEquality.keyOf(keyColumns, columns, row);
            indexed.putIfAbsent(key, row);
        }
        return indexed;
    }

    private static Map<String, Object> cells(List<String> columns, List<Object> row) {
        if (row == null) {
            return null;
        }
        Map<String, Object> cells = new LinkedHashMap<>();
        for (int i = 0; i < columns.size(); i++) {
            cells.put(columns.get(i), i < row.size() ? row.get(i) : null);
        }
        return cells;
    }

    private static boolean differs(List<String> columns, List<Object> expected, List<Object> actual, double tolerance) {
        for (int i = 0; i < columns.size(); i++) {
            Object left = i < expected.size() ? expected.get(i) : null;
            Object right = i < actual.size() ? actual.get(i) : null;
            if (!ValueEquality.equal(left, right, tolerance)) {
                return true;
            }
        }
        return false;
    }

    /** 把 {@code title} / {@code year} 提到行首，供差异页左侧列表显示。 */
    private static void hoist(Map<String, Object> row, List<String> columns, List<Object> values, String column) {
        int index = indexOf(columns, column);
        if (index >= 0 && index < values.size() && values.get(index) != null) {
            row.put(column, values.get(index));
        }
    }

    private static int indexOf(List<String> columns, String column) {
        for (int i = 0; i < columns.size(); i++) {
            if (columns.get(i).equalsIgnoreCase(column)) {
                return i;
            }
        }
        return -1;
    }

    private List<List<Object>> readRows(String raw) {
        try {
            return json.readValue(raw, new TypeReference<List<List<Object>>>() { });
        } catch (IOException ex) {
            throw new IllegalStateException("actual 不是合法的行数组", ex);
        }
    }

    private List<String> toList(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        node.forEach(item -> {
            if (!item.asText("").isBlank()) {
                values.add(item.asText());
            }
        });
        return List.copyOf(values);
    }

    private JsonNode readJson(String raw) {
        try {
            return raw == null || raw.isBlank() ? json.nullNode() : json.readTree(raw);
        } catch (IOException ex) {
            return json.nullNode();
        }
    }
}

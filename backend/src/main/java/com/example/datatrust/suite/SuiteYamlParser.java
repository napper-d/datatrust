package com.example.datatrust.suite;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * 解析并校验 {@code suite.yaml}。
 *
 * <p>只做结构与取值校验，不检查查询文件是否存在（实现文件由各引擎 owner 补齐，
 * 缺失时运行会得到 {@code ERROR}，而不是导入失败）。
 */
@Component
public class SuiteYamlParser {

    private static final Set<String> TIERS = Set.of("core", "coverage", "showcase");
    private static final Set<String> SEVERITIES = Set.of("CRITICAL", "HIGH", "MEDIUM", "LOW");
    private static final Pattern ENGINE_NAME = Pattern.compile("^[a-z0-9][a-z0-9_-]*$");
    private static final Pattern TABLE_NAME = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");

    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory())
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public SuiteDefinition parse(Path suiteYaml) {
        String text;
        try {
            text = Files.readString(suiteYaml);
        } catch (IOException ex) {
            throw new InvalidSuiteException(List.of("无法读取 " + suiteYaml + "：" + ex.getMessage()));
        }
        return parse(text);
    }

    public SuiteDefinition parse(String yamlText) {
        RawSuiteFile file;
        try {
            file = yaml.readValue(yamlText, RawSuiteFile.class);
        } catch (IOException ex) {
            throw new InvalidSuiteException(List.of("YAML 语法错误：" + message(ex)));
        }
        if (file == null || file.suite() == null) {
            throw new InvalidSuiteException(List.of("缺少顶层 suite 节点"));
        }

        List<String> problems = new ArrayList<>();
        RawSuite raw = file.suite();
        requireText(raw.id(), "suite.id", problems);
        requireText(raw.dataset(), "suite.dataset", problems);
        requireText(raw.version(), "suite.version", problems);
        if (raw.cases() == null || raw.cases().isEmpty()) {
            problems.add("suite.cases 不能为空");
        }

        SuiteDefinition.Defaults defaults = defaults(raw.defaults(), problems);
        List<SuiteDefinition.CaseDef> cases = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();

        if (raw.cases() != null) {
            for (int i = 0; i < raw.cases().size(); i++) {
                cases.add(caseDef(raw.cases().get(i), i, defaults, seen, problems));
            }
        }

        if (!problems.isEmpty()) {
            throw new InvalidSuiteException(problems);
        }
        return new SuiteDefinition(
                raw.id().trim(),
                raw.dataset().trim(),
                raw.version().trim(),
                raw.description(),
                defaults,
                List.copyOf(cases),
                yamlText);
    }

    private SuiteDefinition.Defaults defaults(RawDefaults raw, List<String> problems) {
        if (raw == null) {
            return SuiteDefinition.Defaults.standard();
        }
        double tolerance = toDouble(raw.tolerance(), 1e-6, "suite.defaults.tolerance", problems);
        String severity = upper(raw.severity(), "HIGH");
        if (!SEVERITIES.contains(severity)) {
            problems.add("suite.defaults.severity 取值非法：" + severity);
        }
        int timeoutMs = positive(raw.timeoutMs(), 60_000);
        int maxRows = positive(raw.maxRows(), 10_000);
        return new SuiteDefinition.Defaults(tolerance, severity, timeoutMs, maxRows);
    }

    private SuiteDefinition.CaseDef caseDef(
            RawCase raw,
            int index,
            SuiteDefinition.Defaults defaults,
            Set<String> seen,
            List<String> problems) {

        String where = "cases[" + index + "]";
        if (raw == null) {
            problems.add(where + " 为空");
            return new SuiteDefinition.CaseDef("?", null, "core", defaults.severity(),
                    List.of(), Map.of(), List.of(), List.of(), List.of(), null, Map.of(), List.of());
        }

        String queryId = raw.queryId() == null ? null : raw.queryId().trim();
        if (queryId == null || queryId.isEmpty()) {
            problems.add(where + ".queryId 不能为空");
        } else {
            where = "用例 " + queryId;
            if (!seen.add(queryId)) {
                problems.add(where + " 重复定义");
            }
        }

        String tier = lower(raw.tier(), "core");
        if (!TIERS.contains(tier)) {
            problems.add(where + " 的 tier 取值非法：" + tier + "（允许 core / coverage / showcase）");
        }

        String severity = upper(raw.severity(), defaults.severity());
        if (!SEVERITIES.contains(severity)) {
            problems.add(where + " 的 severity 取值非法：" + severity);
        }

        if (raw.output() == null || raw.output().isEmpty()) {
            problems.add(where + " 缺少 output 列定义");
        }
        if (raw.key() == null) {
            problems.add(where + " 缺少 key（行标识列；单行结果写 key: []）");
        }
        List<String> key = raw.key() == null ? List.of() : List.copyOf(raw.key());
        if (!key.isEmpty() && raw.output() != null) {
            for (String column : key) {
                if (!raw.output().contains(column)) {
                    problems.add(where + " 的 key 列 " + column + " 不在 output 中");
                }
            }
        }
        if (key.size() != new LinkedHashSet<>(key).size()) {
            problems.add(where + " 的 key 有重复列：" + key);
        }
        if (raw.golden() == null || raw.golden().isBlank()) {
            problems.add(where + " 缺少 golden");
        }
        if (raw.implementations() == null || raw.implementations().isEmpty()) {
            problems.add(where + " 至少需要一个 implementations 条目");
        }

        List<SuiteDefinition.Implementation> implementations = new ArrayList<>();
        Set<String> engines = new LinkedHashSet<>();
        if (raw.implementations() != null) {
            for (RawImplementation impl : raw.implementations()) {
                if (impl == null) {
                    problems.add(where + " 存在空的 implementation");
                    continue;
                }
                String engine = lower(impl.engine(), null);
                String language = upper(impl.language(), null);
                if (engine == null || !ENGINE_NAME.matcher(engine).matches()) {
                    problems.add(where + " 的 engine 取值非法：" + impl.engine()
                            + "（小写字母/数字/下划线/连字符，且以字母或数字开头）");
                } else if (!engines.add(engine)) {
                    problems.add(where + " 重复声明引擎 " + engine);
                }
                if (impl.file() == null || impl.file().isBlank()) {
                    problems.add(where + " 的 implementation 缺少 file");
                }
                implementations.add(new SuiteDefinition.Implementation(engine, language, impl.file()));
            }
        }

        Map<String, Object> params = raw.params() == null ? Map.of() : new LinkedHashMap<>(raw.params());
        Map<String, String> variants = raw.goldenVariants() == null
                ? Map.of()
                : new LinkedHashMap<>(raw.goldenVariants());
        List<String> tables = new ArrayList<>();
        if (raw.tables() != null) {
            for (String table : raw.tables()) {
                String name = table == null ? "" : table.trim();
                if (name.isEmpty() || !TABLE_NAME.matcher(name).matches()) {
                    problems.add(where + " 的 tables 取值非法：" + table);
                } else if (!tables.contains(name)) {
                    tables.add(name);
                }
            }
        }

        return new SuiteDefinition.CaseDef(
                queryId,
                raw.title(),
                tier,
                severity,
                raw.owners() == null ? List.of() : List.copyOf(raw.owners()),
                params,
                List.copyOf(tables),
                raw.output() == null ? List.of() : List.copyOf(raw.output()),
                key,
                raw.golden(),
                variants,
                List.copyOf(implementations));
    }

    private static void requireText(String value, String field, List<String> problems) {
        if (value == null || value.isBlank()) {
            problems.add(field + " 不能为空");
        }
    }

    private static String message(IOException ex) {
        return ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage().split("\n")[0];
    }

    private static double toDouble(Object value, double fallback, String field, List<String> problems) {
        if (value == null) {
            return fallback;
        }
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return Double.parseDouble(value.toString().trim());
        } catch (NumberFormatException ex) {
            problems.add(field + " 不是合法数字：" + value);
            return fallback;
        }
    }

    private static int positive(Integer value, int fallback) {
        return value == null || value <= 0 ? fallback : value;
    }

    private static String upper(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.trim().toUpperCase(Locale.ROOT);
    }

    private static String lower(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }

    // ---------------------------------------------------------------------
    // 原始结构：只用于反序列化，字段名与 suite.yaml 一一对应。
    // ---------------------------------------------------------------------

    record RawSuiteFile(RawSuite suite) {
    }

    record RawSuite(
            String id,
            String dataset,
            String version,
            String description,
            RawDefaults defaults,
            List<RawCase> cases
    ) {
    }

    record RawDefaults(Object tolerance, String severity, Integer timeoutMs, Integer maxRows) {
    }

    record RawCase(
            String queryId,
            String title,
            String tier,
            String severity,
            List<String> owners,
            Map<String, Object> params,
            List<String> tables,
            List<String> output,
            List<String> key,
            String golden,
            Map<String, String> goldenVariants,
            List<RawImplementation> implementations
    ) {
    }

    record RawImplementation(String engine, String language, String file) {
    }
}

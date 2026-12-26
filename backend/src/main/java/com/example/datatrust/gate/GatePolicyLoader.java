package com.example.datatrust.gate;

import com.example.datatrust.config.PackLocator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 读取 {@code packs/{packId}/gate.yaml} 并做结构校验。
 *
 * <p>和 {@code RulePackLoader} 一样，校验放在加载阶段：策略文件写错应该在运行时立刻暴露，
 * 而不是悄悄回落到默认值。只有「文件不存在」或「定位不到 pack」才由调用方回落内置默认策略。
 */
@Component
public class GatePolicyLoader {

    private static final Set<String> GATE_KEYS = Set.of("policy", "exitCodes");
    private static final Set<String> POLICY_KEYS = Set.of(
            "requireAllPass",
            "blockOnCaseFailure",
            "blockOnCriticalAssertion",
            "blockOnCoreQueryFailure",
            "warnOnAcceptedOnly",
            "warnOnFixtureOnly",
            "warnPerformanceRegression",
            "ignoreSeverity");
    private static final Set<String> EXIT_KEYS = Set.of("PASS", "WARN", "BLOCK");
    private static final Set<String> SEVERITIES = Set.of("CRITICAL", "HIGH", "MEDIUM", "LOW");

    private final PackLocator packs;
    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());

    public GatePolicyLoader(PackLocator packs) {
        this.packs = packs;
    }

    /** 一次加载的结果：策略本身 + 来源（{@code packs/<id>/gate.yaml} 或内置默认值）。 */
    public record Loaded(GatePolicy policy, String source) {
    }

    /** 读取指定 pack 的 gate.yaml；文件不存在时返回内置默认策略。 */
    public Loaded load(String packId) {
        Path dir = packs.packDir(packId);
        Path file = dir.resolve("gate.yaml");
        if (!Files.isRegularFile(file)) {
            return new Loaded(GatePolicy.defaults(), GatePolicy.SOURCE_DEFAULTS);
        }
        try {
            return new Loaded(parse(yaml.readTree(file.toFile())),
                    "packs/" + dir.getFileName() + "/gate.yaml");
        } catch (IOException ex) {
            throw new IllegalStateException("读取 gate.yaml 失败：" + file + "：" + ex.getMessage(), ex);
        }
    }

    /** 解析并校验已读入的 YAML 树，便于测试直接构造输入。 */
    public GatePolicy parse(JsonNode root) {
        GatePolicy defaults = GatePolicy.defaults();
        if (root == null || !root.path("gate").isObject()) {
            throw new IllegalStateException("gate.yaml 缺少 gate 对象");
        }
        JsonNode gate = root.path("gate");
        gate.fieldNames().forEachRemaining(name -> {
            if (!GATE_KEYS.contains(name)) {
                throw new IllegalStateException("gate.yaml 的 gate 含未知字段：" + name);
            }
        });
        JsonNode policy = gate.path("policy");
        if (!policy.isObject()) {
            throw new IllegalStateException("gate.yaml 缺少 gate.policy 对象");
        }
        policy.fieldNames().forEachRemaining(name -> {
            if (!POLICY_KEYS.contains(name)) {
                throw new IllegalStateException("gate.yaml 的 gate.policy 含未知字段：" + name);
            }
        });

        boolean requireAllPass = bool(policy, "requireAllPass", defaults.requireAllPass());
        boolean blockOnCaseFailure = bool(policy, "blockOnCaseFailure", defaults.blockOnCaseFailure());
        boolean blockOnCriticalAssertion = bool(policy, "blockOnCriticalAssertion",
                defaults.blockOnCriticalAssertion());
        boolean blockOnCoreQueryFailure = bool(policy, "blockOnCoreQueryFailure",
                defaults.blockOnCoreQueryFailure());
        boolean warnOnAcceptedOnly = bool(policy, "warnOnAcceptedOnly", defaults.warnOnAcceptedOnly());
        boolean warnOnFixtureOnly = bool(policy, "warnOnFixtureOnly", defaults.warnOnFixtureOnly());
        double warnPerformanceRegression = number(policy, "warnPerformanceRegression",
                defaults.warnPerformanceRegression());
        if (!Double.isFinite(warnPerformanceRegression) || warnPerformanceRegression < 0) {
            throw new IllegalStateException("gate.yaml 的 gate.policy.warnPerformanceRegression 必须是非负数");
        }
        List<String> ignoreSeverity = severities(policy, "ignoreSeverity", defaults.ignoreSeverity());
        Map<String, Integer> exitCodes = exitCodes(gate, defaults.exitCodes());

        return new GatePolicy(
                requireAllPass,
                blockOnCaseFailure,
                blockOnCriticalAssertion,
                blockOnCoreQueryFailure,
                warnOnAcceptedOnly,
                warnOnFixtureOnly,
                warnPerformanceRegression,
                ignoreSeverity,
                exitCodes);
    }

    private static boolean bool(JsonNode policy, String key, boolean fallback) {
        JsonNode node = policy.path(key);
        if (node.isMissingNode() || node.isNull()) {
            return fallback;
        }
        if (!node.isBoolean()) {
            throw new IllegalStateException("gate.yaml 的 gate.policy." + key + " 必须是布尔值");
        }
        return node.booleanValue();
    }

    private static double number(JsonNode policy, String key, double fallback) {
        JsonNode node = policy.path(key);
        if (node.isMissingNode() || node.isNull()) {
            return fallback;
        }
        if (!node.isNumber()) {
            throw new IllegalStateException("gate.yaml 的 gate.policy." + key + " 必须是数字");
        }
        return node.doubleValue();
    }

    private static List<String> severities(JsonNode policy, String key, List<String> fallback) {
        JsonNode node = policy.path(key);
        if (node.isMissingNode() || node.isNull()) {
            return fallback;
        }
        if (!node.isArray()) {
            throw new IllegalStateException("gate.yaml 的 gate.policy." + key + " 必须是数组");
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            if (!item.isTextual()) {
                throw new IllegalStateException("gate.yaml 的 gate.policy." + key + " 只能包含字符串");
            }
            String severity = item.asText().trim().toUpperCase(Locale.ROOT);
            if (!SEVERITIES.contains(severity)) {
                throw new IllegalStateException("gate.yaml 的 gate.policy." + key
                        + " 含未知严重级别：" + item.asText());
            }
            if (!values.contains(severity)) {
                values.add(severity);
            }
        }
        return List.copyOf(values);
    }

    private static Map<String, Integer> exitCodes(JsonNode gate, Map<String, Integer> fallback) {
        JsonNode node = gate.path("exitCodes");
        if (node.isMissingNode() || node.isNull()) {
            return fallback;
        }
        if (!node.isObject()) {
            throw new IllegalStateException("gate.yaml 的 gate.exitCodes 必须是对象");
        }
        node.fieldNames().forEachRemaining(name -> {
            if (!EXIT_KEYS.contains(name)) {
                throw new IllegalStateException("gate.yaml 的 gate.exitCodes 含未知字段：" + name);
            }
        });
        Map<String, Integer> codes = new LinkedHashMap<>(fallback);
        for (String key : EXIT_KEYS) {
            JsonNode value = node.path(key);
            if (value.isMissingNode() || value.isNull()) {
                continue;
            }
            if (!value.isIntegralNumber()) {
                throw new IllegalStateException("gate.yaml 的 gate.exitCodes." + key + " 必须是整数");
            }
            codes.put(key, value.intValue());
        }
        return codes;
    }
}

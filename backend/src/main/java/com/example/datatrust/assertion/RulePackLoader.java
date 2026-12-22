package com.example.datatrust.assertion;

import com.example.datatrust.config.PackLocator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * 读取 {@code packs/{packId}/rules.yaml} 并做结构校验。
 *
 * <p>校验放在加载阶段而不是拼 SQL 时：规则文件写错应该在运行时立刻暴露，
 * 并且所有表名/列名只允许 {@code [a-z][a-z0-9_]*}，拼进 SQL 前不接收任何自由文本。
 */
@Component
public class RulePackLoader {

    private static final Pattern IDENTIFIER = Pattern.compile("[a-z][a-z0-9_]*");
    private static final Pattern RULE_ID = Pattern.compile("[A-Za-z][A-Za-z0-9_]*");
    private static final Pattern ENGINE_NAME = Pattern.compile("[a-z0-9][a-z0-9_-]*");
    private static final Set<String> SEVERITIES = Set.of("CRITICAL", "HIGH", "MEDIUM", "LOW");
    private static final BigDecimal ONE = BigDecimal.ONE;

    private final PackLocator packs;
    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());

    public RulePackLoader(PackLocator packs) {
        this.packs = packs;
    }

    /** 读取指定 pack 的规则；文件不存在时返回空列表。 */
    public List<Rule> load(String packId) {
        Path file = packs.packDir(packId).resolve("rules.yaml");
        if (!Files.isRegularFile(file)) {
            return List.of();
        }
        try {
            return parse(yaml.readTree(file.toFile()));
        } catch (IOException ex) {
            throw new IllegalStateException("读取 rules.yaml 失败：" + file + "：" + ex.getMessage(), ex);
        }
    }

    /** 解析并校验已读入的 YAML 树，便于测试直接构造输入。 */
    public List<Rule> parse(JsonNode root) {
        if (root == null || !root.path("rules").isArray()) {
            throw new IllegalStateException("rules.yaml 缺少 rules 数组");
        }
        List<Rule> rules = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        for (JsonNode node : root.path("rules")) {
            Rule rule = yaml.convertValue(node, Rule.class);
            validate(rule);
            if (!ids.add(rule.id())) {
                throw new IllegalStateException("rules.yaml 存在重复规则 id：" + rule.id());
            }
            rules.add(rule);
        }
        return List.copyOf(rules);
    }

    private static void validate(Rule rule) {
        if (rule.id() == null || !RULE_ID.matcher(rule.id()).matches()) {
            throw new IllegalStateException("规则 id 非法：" + rule.id());
        }
        if (rule.type() == null) {
            throw new IllegalStateException("规则 " + rule.id() + " 缺少 type");
        }
        if (rule.severity() == null || !SEVERITIES.contains(rule.severity())) {
            throw new IllegalStateException("规则 " + rule.id() + " 的 severity 必须是 " + SEVERITIES);
        }
        if (rule.engine() == null || !ENGINE_NAME.matcher(rule.engine()).matches()) {
            throw new IllegalStateException("规则 " + rule.id() + " 的 engine 非法：" + rule.engine());
        }
        if (rule.params() == null) {
            throw new IllegalStateException("规则 " + rule.id() + " 缺少 params");
        }
        String[] target = target(rule);
        Rule.Params params = rule.params();
        switch (rule.type()) {
            case UNIQUENESS -> {
                requireTableOnly(rule, target);
                requireIdentifiers(rule, "columns", params.columns());
            }
            case FOREIGN_KEY -> {
                requireTableOnly(rule, target);
                requireIdentifiers(rule, "childColumns", params.childColumns());
                requireIdentifiers(rule, "parentColumns", params.parentColumns());
                if (params.childColumns().size() != params.parentColumns().size()) {
                    throw new IllegalStateException("规则 " + rule.id() + " 的 childColumns 与 parentColumns 数量必须一致");
                }
                identifier(rule, "parentTable", params.parentTable());
            }
            case NULL_RATE -> {
                requireColumn(rule, target);
                BigDecimal maxRate = params.maxRate();
                if (maxRate == null || maxRate.signum() < 0 || maxRate.compareTo(ONE) > 0) {
                    throw new IllegalStateException("规则 " + rule.id() + " 的 maxRate 必须在 [0, 1] 内");
                }
            }
            case VALUE_RANGE -> {
                requireColumn(rule, target);
                boolean hasAllowed = params.allowed() != null && !params.allowed().isEmpty();
                boolean hasRange = params.min() != null || params.max() != null;
                if (hasAllowed == hasRange) {
                    throw new IllegalStateException("规则 " + rule.id() + " 必须且只能提供 allowed 或 min/max 之一");
                }
                if (hasAllowed) {
                    if (params.allowed().stream().anyMatch(value -> value == null || value.isBlank())) {
                        throw new IllegalStateException("规则 " + rule.id() + " 的 allowed 不能包含空值");
                    }
                } else if (params.min() == null || params.max() == null || params.min() > params.max()) {
                    throw new IllegalStateException("规则 " + rule.id() + " 的 min/max 不完整或 min > max");
                }
            }
        }
    }

    private static String[] target(Rule rule) {
        if (rule.target() == null || rule.target().isBlank()) {
            throw new IllegalStateException("规则 " + rule.id() + " 缺少 target");
        }
        String[] parts = rule.target().split("\\.", -1);
        if (parts.length < 1 || parts.length > 2) {
            throw new IllegalStateException("规则 " + rule.id() + " 的 target 必须是 table 或 table.column：" + rule.target());
        }
        for (String part : parts) {
            identifier(rule, "target", part);
        }
        return parts;
    }

    private static void requireTableOnly(Rule rule, String[] target) {
        if (target.length != 1) {
            throw new IllegalStateException("规则 " + rule.id() + " 的 target 必须是表名：" + rule.target());
        }
    }

    private static void requireColumn(Rule rule, String[] target) {
        if (target.length != 2) {
            throw new IllegalStateException("规则 " + rule.id() + " 的 target 必须是 table.column：" + rule.target());
        }
    }

    private static void requireIdentifiers(Rule rule, String field, List<String> values) {
        if (values == null || values.isEmpty()) {
            throw new IllegalStateException("规则 " + rule.id() + " 缺少 params." + field);
        }
        for (String value : values) {
            identifier(rule, field, value);
        }
    }

    private static void identifier(Rule rule, String field, String value) {
        if (value == null || !IDENTIFIER.matcher(value).matches()) {
            throw new IllegalStateException("规则 " + rule.id() + " 的 " + field + " 含非法表名或列名：" + value);
        }
    }
}

package com.example.datatrust.config;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 统一解析引擎配置里的 {@code ${ENV:default}} 占位符。
 *
 * <p>凭据只以占位符形式写进 pack 的 {@code engines/*.yaml}，运行时从环境变量 / Spring Environment
 * 取值，不落库。规则：
 * <ol>
 *   <li>先查 {@code Environment} 中的同名属性（环境变量、系统属性、测试用的 MockEnvironment 都算）；</li>
 *   <li>没有值时使用占位符里显式写的默认值（例如 {@code ${HIVE_PASSWORD:}} → 空串）；</li>
 *   <li>仍未命中时保留历史兼容：{@code POSTGRES_PASSWORD} 回退到 {@code datatrust.target.postgres-password}
 *       （application.yml 里默认 {@code datatrust}，与本地 docker compose 一致）；</li>
 *   <li>其它情况返回空串。</li>
 * </ol>
 *
 * <p>没有任何占位符的明文值原样返回，方便本地临时调试。
 */
@Component
public class EnvPlaceholders {

    private static final Pattern PLACEHOLDER =
            Pattern.compile("\\$\\{([A-Za-z_][A-Za-z0-9_]*)(?::([^}]*))?}");

    private final Environment environment;

    public EnvPlaceholders(Environment environment) {
        this.environment = environment;
    }

    /** 解析整段字符串中的所有占位符；null / 空白返回空串。 */
    public String resolve(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        Matcher matcher = PLACEHOLDER.matcher(raw);
        StringBuilder resolved = new StringBuilder(raw.length());
        while (matcher.find()) {
            String value = lookup(matcher.group(1), matcher.group(2));
            matcher.appendReplacement(resolved, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(resolved);
        return resolved.toString();
    }

    private String lookup(String name, String explicitDefault) {
        String value = environment.getProperty(name);
        if (value != null && !value.isBlank()) {
            return value;
        }
        if (explicitDefault != null) {
            return explicitDefault;
        }
        if ("POSTGRES_PASSWORD".equals(name)) {
            String legacy = environment.getProperty("datatrust.target.postgres-password");
            if (legacy != null) {
                return legacy;
            }
        }
        return "";
    }
}

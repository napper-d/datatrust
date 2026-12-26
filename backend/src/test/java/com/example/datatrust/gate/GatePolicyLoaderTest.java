package com.example.datatrust.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.datatrust.config.PackLocator;
import com.example.datatrust.config.PackProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * gate.yaml 加载与校验。纯文件解析，不启动 Spring、不连数据库。
 */
class GatePolicyLoaderTest {

    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());

    @TempDir
    Path packsRoot;

    @Test
    void loadsPolicyAndExitCodesFromPackGateYaml() throws IOException {
        writePack("demo", """
                gate:
                  policy:
                    requireAllPass: false
                    blockOnCaseFailure: false
                    blockOnCriticalAssertion: false
                    blockOnCoreQueryFailure: true
                    warnOnAcceptedOnly: false
                    warnOnFixtureOnly: false
                    warnPerformanceRegression: 0.5
                    ignoreSeverity: [LOW, MEDIUM]
                  exitCodes:
                    PASS: 0
                    WARN: 2
                    BLOCK: 3
                """);

        GatePolicyLoader.Loaded loaded = loader().load("demo");

        assertThat(loaded.source()).isEqualTo("packs/demo/gate.yaml");
        GatePolicy policy = loaded.policy();
        assertThat(policy.requireAllPass()).isFalse();
        assertThat(policy.blockOnCaseFailure()).isFalse();
        assertThat(policy.blockOnCriticalAssertion()).isFalse();
        assertThat(policy.blockOnCoreQueryFailure()).isTrue();
        assertThat(policy.warnOnAcceptedOnly()).isFalse();
        assertThat(policy.warnOnFixtureOnly()).isFalse();
        assertThat(policy.warnPerformanceRegression()).isEqualTo(0.5);
        assertThat(policy.ignoreSeverity()).containsExactly("LOW", "MEDIUM");
        assertThat(policy.exitCodes()).containsExactly(
                Map.entry("PASS", 0), Map.entry("WARN", 2), Map.entry("BLOCK", 3));
    }

    @Test
    void missingGateYamlFallsBackToBuiltInDefaults() throws IOException {
        writePack("demo", null);

        GatePolicyLoader.Loaded loaded = loader().load("demo");

        assertThat(loaded.source()).isEqualTo(GatePolicy.SOURCE_DEFAULTS);
        assertThat(loaded.policy()).isEqualTo(GatePolicy.defaults());
    }

    @Test
    void partialPolicyKeepsDefaultsForMissingKeys() throws IOException {
        writePack("demo", """
                gate:
                  policy:
                    blockOnCaseFailure: false
                """);

        GatePolicy policy = loader().load("demo").policy();

        assertThat(policy.blockOnCaseFailure()).isFalse();
        assertThat(policy.requireAllPass()).isTrue();
        assertThat(policy.blockOnCriticalAssertion()).isTrue();
        assertThat(policy.ignoreSeverity()).containsExactly("LOW");
        assertThat(policy.exitCodes()).containsEntry("BLOCK", 1);
    }

    @Test
    void shippedMovieDwGateYamlMatchesBuiltInDefaults() {
        GatePolicyLoader.Loaded loaded =
                new GatePolicyLoader(new PackLocator(new PackProperties("../packs"))).load("movie-dw");

        assertThat(loaded.source()).isEqualTo("packs/movie-dw/gate.yaml");
        assertThat(loaded.policy()).isEqualTo(GatePolicy.defaults());
    }

    @Test
    void rejectsUnknownPolicyKey() {
        assertThatThrownBy(() -> parse("""
                gate:
                  policy:
                    blockOnCaseFailur: false
                """))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("未知字段");
    }

    @Test
    void rejectsNonBooleanSwitch() {
        assertThatThrownBy(() -> parse("""
                gate:
                  policy:
                    requireAllPass: "yes"
                """))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("必须是布尔值");
    }

    @Test
    void rejectsUnknownSeverityInIgnoreList() {
        assertThatThrownBy(() -> parse("""
                gate:
                  policy:
                    ignoreSeverity: [LOW, LOWE]
                """))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("未知严重级别");
    }

    @Test
    void rejectsNegativePerformanceThreshold() {
        assertThatThrownBy(() -> parse("""
                gate:
                  policy:
                    warnPerformanceRegression: -0.1
                """))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("非负数");
    }

    @Test
    void rejectsMissingGateObject() {
        assertThatThrownBy(() -> parse("policy: {}"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("缺少 gate 对象");
    }

    @Test
    void rejectsUnknownOrNonIntegerExitCode() {
        assertThatThrownBy(() -> parse("""
                gate:
                  policy: {}
                  exitCodes:
                    SKIP: 2
                """))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("未知字段");
        assertThatThrownBy(() -> parse("""
                gate:
                  policy: {}
                  exitCodes:
                    BLOCK: "1"
                """))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("必须是整数");
    }

    private GatePolicyLoader loader() {
        return new GatePolicyLoader(new PackLocator(new PackProperties(packsRoot.toString())));
    }

    private GatePolicy parse(String content) throws IOException {
        return new GatePolicyLoader(new PackLocator(new PackProperties(packsRoot.toString())))
                .parse(yaml.readTree(content));
    }

    private void writePack(String packId, String gateYaml) throws IOException {
        Path dir = packsRoot.resolve(packId);
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("suite.yaml"), "suite: {}\n");
        if (gateYaml != null) {
            Files.writeString(dir.resolve("gate.yaml"), gateYaml);
        }
    }
}

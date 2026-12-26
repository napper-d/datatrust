package com.example.datatrust.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.datatrust.assertion.AssertionResultRepository;
import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.config.PackLocator;
import com.example.datatrust.config.PackProperties;
import com.example.datatrust.issue.IssueRepository;
import com.example.datatrust.suite.QueryCase;
import com.example.datatrust.suite.QueryCaseRepository;
import com.example.datatrust.suite.TestResult;
import com.example.datatrust.suite.TestResultRepository;
import com.example.datatrust.suite.TestRun;
import com.example.datatrust.suite.TestRunRepository;
import com.example.datatrust.suite.TestSuite;
import com.example.datatrust.suite.TestSuiteRepository;
import com.example.datatrust.web.dto.GateView;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * GateService 的 pack 策略接线：按运行所属套件读 gate.yaml，并把实际使用的策略写进快照。
 */
class GateServiceTest {

    @TempDir
    Path packsRoot;

    @Test
    void evaluateUsesGateYamlFromRunPackAndStoresSnapshot() throws IOException {
        Path demo = packsRoot.resolve("demo");
        Files.createDirectories(demo);
        Files.writeString(demo.resolve("suite.yaml"), "suite: {}\n");
        Files.writeString(demo.resolve("gate.yaml"), """
                gate:
                  policy:
                    requireAllPass: false
                    blockOnCaseFailure: false
                    ignoreSeverity: [LOW, MEDIUM]
                  exitCodes:
                    PASS: 0
                    WARN: 2
                    BLOCK: 3
                """);

        Fixture fixture = new Fixture(packsRoot);

        GateView view = fixture.service.evaluate(7L);

        // blockOnCaseFailure=false 让单条未豁免失败降级为 WARN，requireAllPass=false 不再因缺失实现阻断
        assertThat(view.decision()).isEqualTo("WARN");
        assertThat(view.reasons()).extracting(GateReason::code).containsExactly("CASE_FAILED");
        assertThat(view.policy()).containsEntry("source", "packs/demo/gate.yaml");
        assertThat(view.policy()).containsEntry("requireAllPass", false);
        assertThat(view.policy()).containsEntry("blockOnCaseFailure", false);
        assertThat(view.policy()).containsEntry("ignoreSeverity", List.of("LOW", "MEDIUM"));
        assertThat(view.policy()).containsEntry("exitCodes", Map.of("PASS", 0, "WARN", 2, "BLOCK", 3));

        GateResult saved = fixture.saved;
        assertThat(saved.getDecision()).isEqualTo("WARN");
        assertThat(saved.getPolicy()).contains("\"source\":\"packs/demo/gate.yaml\"");
        assertThat(saved.getPolicy()).contains("\"blockOnCaseFailure\":false");
        assertThat(saved.getPolicy()).contains("\"exitCodes\":{\"PASS\":0,\"WARN\":2,\"BLOCK\":3}");
    }

    @Test
    void missingGateYamlFallsBackToBuiltInDefaultsAndBlocksFailure() throws IOException {
        Path demo = packsRoot.resolve("demo");
        Files.createDirectories(demo);
        Files.writeString(demo.resolve("suite.yaml"), "suite: {}\n");

        Fixture fixture = new Fixture(packsRoot);

        GateView view = fixture.service.evaluate(7L);

        assertThat(view.decision()).isEqualTo("BLOCK");
        assertThat(view.policy()).containsEntry("source", GatePolicy.SOURCE_DEFAULTS);
        assertThat(view.policy()).containsEntry("blockOnCaseFailure", true);
        assertThat(view.policy()).containsEntry("exitCodes", Map.of("PASS", 0, "WARN", 0, "BLOCK", 1));
    }

    @Test
    void latestReturnsStoredPolicySnapshot() {
        TestRun run = run();
        GateResult stored = new GateResult();
        stored.setRunId(7L);
        stored.setDecision("PASS");
        stored.setScore(100);
        stored.setLabel("通过");
        stored.setPolicy("{\"source\":\"packs/demo/gate.yaml\",\"requireAllPass\":true}");
        stored.setReasons("[]");

        TestRunRepository runs = mock(TestRunRepository.class);
        when(runs.findById(7L)).thenReturn(Optional.of(run));
        TestResultRepository results = mock(TestResultRepository.class);
        when(results.findByRunIdOrderByIdAsc(7L)).thenReturn(List.of());
        AssertionResultRepository assertions = mock(AssertionResultRepository.class);
        when(assertions.findByRunId(7L)).thenReturn(List.of());
        GateResultRepository gates = mock(GateResultRepository.class);
        when(gates.findTopByRunIdOrderByCreatedAtDesc(7L)).thenReturn(Optional.of(stored));

        GateService service = new GateService(
                runs, mock(QueryCaseRepository.class), results, assertions,
                mock(EngineProfileRepository.class), mock(IssueRepository.class), gates,
                mock(TestSuiteRepository.class), new GateEvaluator(),
                new GatePolicyLoader(new PackLocator(new PackProperties(packsRoot.toString()))),
                new ObjectMapper());

        GateView view = service.latest(7L).orElseThrow();

        assertThat(view.policy()).containsEntry("source", "packs/demo/gate.yaml");
        assertThat(view.policy()).containsEntry("requireAllPass", true);
    }

    private static TestRun run() {
        TestRun run = new TestRun();
        run.setId(7L);
        run.setSuiteId(3L);
        run.setContractVersion("v1");
        return run;
    }

    private static final class Fixture {
        final GateService service;
        GateResult saved;

        Fixture(Path packsRoot) {
            TestRunRepository runs = mock(TestRunRepository.class);
            QueryCaseRepository cases = mock(QueryCaseRepository.class);
            TestResultRepository results = mock(TestResultRepository.class);
            AssertionResultRepository assertions = mock(AssertionResultRepository.class);
            EngineProfileRepository engines = mock(EngineProfileRepository.class);
            IssueRepository issues = mock(IssueRepository.class);
            GateResultRepository gates = mock(GateResultRepository.class);
            TestSuiteRepository suites = mock(TestSuiteRepository.class);

            TestRun run = run();
            TestSuite suite = new TestSuite();
            suite.setId(3L);
            suite.setDefinition("{\"source\":\"packs/demo\"}");
            QueryCase queryCase = new QueryCase();
            queryCase.setId(11L);
            queryCase.setSuiteId(3L);
            queryCase.setQueryId("B01");
            queryCase.setSeverity("HIGH");
            queryCase.setDefinition("{\"implementations\":[{\"engine\":\"postgres\"}]}");
            EngineProfile engine = new EngineProfile();
            engine.setId(21L);
            engine.setName("postgres");
            TestResult result = new TestResult();
            result.setId(101L);
            result.setRunId(7L);
            result.setQueryCaseId(11L);
            result.setEngineProfileId(21L);
            result.setStatus("FAIL");
            result.setLayer("CONFORMANCE");
            result.setEvidenceSource("LIVE");

            when(runs.findById(7L)).thenReturn(Optional.of(run));
            when(suites.findById(3L)).thenReturn(Optional.of(suite));
            when(cases.findBySuiteIdOrderByQueryIdAsc(3L)).thenReturn(List.of(queryCase));
            when(engines.findAll()).thenReturn(List.of(engine));
            when(results.findByRunIdOrderByIdAsc(7L)).thenReturn(List.of(result));
            when(assertions.findByRunId(7L)).thenReturn(List.of());
            when(issues.findAllByOrderByUpdatedAtDesc()).thenReturn(List.of());
            when(gates.findTopByRunIdOrderByCreatedAtDesc(7L)).thenReturn(Optional.empty());
            when(gates.save(any(GateResult.class))).thenAnswer(invocation -> {
                saved = invocation.getArgument(0);
                return saved;
            });

            this.service = new GateService(
                    runs, cases, results, assertions, engines, issues, gates, suites,
                    new GateEvaluator(),
                    new GatePolicyLoader(new PackLocator(new PackProperties(packsRoot.toString()))),
                    new ObjectMapper());
        }
    }
}

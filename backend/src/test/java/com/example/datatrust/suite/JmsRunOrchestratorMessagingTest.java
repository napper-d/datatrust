package com.example.datatrust.suite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.datatrust.common.QueueNames;
import com.example.datatrust.config.JmsConfig;
import com.example.datatrust.gate.AcceptanceService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jms.JmsAutoConfiguration;
import org.springframework.boot.autoconfigure.jms.activemq.ActiveMQAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jms.core.JmsTemplate;

/**
 * 用真实的内嵌 ActiveMQ（vm://）跑一遍：submit → 队列 → @JmsListener → CaseRunner → 收尾。
 * 不连 PostgreSQL；Repository 用内存替身。没有 Docker 也能验证 JMS 监听真的接上了。
 */
class JmsRunOrchestratorMessagingTest {

    private static final long RUN_ID = 7L;
    private static final long SUITE_ID = 10L;

    @Configuration
    static class OrchestratorConfig {
        @Bean
        JmsRunOrchestrator testOrchestrator(
                TestRunRepository runs,
                TestSuiteRepository suites,
                QueryCaseRepository cases,
                CasePlanner planner,
                CaseRunner runner,
                AcceptanceService acceptance,
                JmsTemplate jms,
                ObjectMapper json) {
            return new JmsRunOrchestrator(
                    runs, suites, cases, planner, runner, acceptance, jms, json, 1L);
        }
    }

    @Test
    void submitTravelsThroughEmbeddedActiveMqAndTheListenerCompletesTheRun() {
        Scenario s = new Scenario();
        String broker = "vm://datatrust-test-" + System.nanoTime()
                + "?broker.persistent=false&broker.useJmx=false";

        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        ActiveMQAutoConfiguration.class, JmsAutoConfiguration.class))
                .withPropertyValues(
                        "spring.activemq.broker-url=" + broker,
                        "spring.activemq.in-memory=false")
                .withUserConfiguration(JmsConfig.class, OrchestratorConfig.class)
                .withBean(TestRunRepository.class, () -> s.runs)
                .withBean(TestSuiteRepository.class, () -> s.suites)
                .withBean(QueryCaseRepository.class, () -> s.cases)
                .withBean(CasePlanner.class, () -> s.planner)
                .withBean(CaseRunner.class, () -> s.runner)
                .withBean(AcceptanceService.class, () -> s.acceptance)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    JmsRunOrchestrator orchestrator = context.getBean(JmsRunOrchestrator.class);

                    orchestrator.submit(RUN_ID);

                    long deadline = System.currentTimeMillis() + 10_000L;
                    while (System.currentTimeMillis() < deadline
                            && orchestrator.progress(RUN_ID).state() != RunState.SUCCESS) {
                        Thread.sleep(25L);
                    }

                    assertThat(orchestrator.progress(RUN_ID).state()).isEqualTo(RunState.SUCCESS);
                    assertThat(orchestrator.progress(RUN_ID).completed()).isEqualTo(1);
                    assertThat(s.store.get(RUN_ID).getStatus()).isEqualTo("SUCCESS");
                    verify(s.runner, times(1)).run(
                            any(TestRun.class), any(TestSuite.class), any(QueryCase.class), anyString());
                    verify(s.acceptance, times(1)).onRunFinished(RUN_ID);
                });
    }

    /** 一场景：1 个用例、1 个 engine 实现；CaseRunner 直接返回 PASS。 */
    private static final class Scenario {
        final Map<Long, TestRun> store = new ConcurrentHashMap<>();
        final TestRun run = new TestRun();
        final TestSuite suite = new TestSuite();
        final QueryCase queryCase = new QueryCase();
        final TestRunRepository runs = mock(TestRunRepository.class);
        final TestSuiteRepository suites = mock(TestSuiteRepository.class);
        final QueryCaseRepository cases = mock(QueryCaseRepository.class);
        final CasePlanner planner = mock(CasePlanner.class);
        final CaseRunner runner = mock(CaseRunner.class);
        final AcceptanceService acceptance = mock(AcceptanceService.class);

        Scenario() {
            run.setId(RUN_ID);
            run.setSuiteId(SUITE_ID);
            run.setStatus(RunState.PENDING.name());
            run.setTriggeredBy("MANUAL");
            run.setTotalCases(1);
            run.setCompletedCases(0);
            run.setSummary("{}");
            run.setCreatedAt(Instant.now());
            store.put(RUN_ID, run);
            when(runs.findById(anyLong())).thenAnswer(invocation ->
                    Optional.ofNullable(store.get(invocation.getArgument(0))));
            when(runs.save(any(TestRun.class))).thenAnswer(invocation -> {
                TestRun saved = invocation.getArgument(0);
                store.put(saved.getId(), saved);
                return saved;
            });

            suite.setId(SUITE_ID);
            suite.setName("movie-dw");
            when(suites.findById(SUITE_ID)).thenReturn(Optional.of(suite));

            queryCase.setId(1L);
            queryCase.setSuiteId(SUITE_ID);
            queryCase.setQueryId("B01");
            queryCase.setDefinition("{}");
            when(cases.findBySuiteIdOrderByQueryIdAsc(SUITE_ID)).thenReturn(List.of(queryCase));
            when(planner.implementations(queryCase)).thenReturn(List.of("postgres"));
            when(runner.run(any(TestRun.class), any(TestSuite.class), any(QueryCase.class), anyString()))
                    .thenReturn(new CaseOutcome("B01", "postgres", "PASS", 1, 1L, "LIVE", null));
        }
    }
}

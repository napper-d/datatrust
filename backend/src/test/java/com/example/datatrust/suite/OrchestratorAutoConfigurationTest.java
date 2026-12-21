package com.example.datatrust.suite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.example.datatrust.config.OrchestratorAutoConfiguration;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * M3 注册实现后，兜底编排器必须自动让位。
 */
class OrchestratorAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(OrchestratorAutoConfiguration.class))
            .withBean(TestRunRepository.class, () -> mock(TestRunRepository.class))
            .withBean(ObjectMapper.class, ObjectMapper::new);

    @Test
    void registersTheFallbackWhenNoImplementationExists() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(RunOrchestrator.class);
            assertThat(context.getBean(RunOrchestrator.class)).isInstanceOf(FallbackRunOrchestrator.class);
        });
    }

    @Test
    void backsOffAsSoonAsAnImplementationBeanExists() {
        runner.withBean(RunOrchestrator.class, StubOrchestrator::new)
                .run(context -> {
                    assertThat(context).hasSingleBean(RunOrchestrator.class);
                    assertThat(context.getBean(RunOrchestrator.class)).isInstanceOf(StubOrchestrator.class);
                });
    }

    static final class StubOrchestrator implements RunOrchestrator {
        @Override
        public void submit(long runId) {
        }

        @Override
        public void cancel(long runId) {
        }

        @Override
        public RunProgress progress(long runId) {
            return null;
        }
    }
}

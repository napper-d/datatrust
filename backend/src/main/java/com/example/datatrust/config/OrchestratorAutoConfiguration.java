package com.example.datatrust.config;

import com.example.datatrust.suite.FallbackRunOrchestrator;
import com.example.datatrust.suite.RunOrchestrator;
import com.example.datatrust.suite.TestRunRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * 只有在容器里没有 {@link RunOrchestrator} 实现时才注册兜底编排器。
 *
 * <p>写成自动配置而不是普通 {@code @Configuration}：自动配置在所有用户 bean 之后处理，
 * {@code @ConditionalOnMissingBean} 才能可靠地看到 M3 的实现。M3 一交付，兜底自动消失。
 */
@AutoConfiguration
public class OrchestratorAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(RunOrchestrator.class)
    RunOrchestrator fallbackRunOrchestrator(TestRunRepository runs, ObjectMapper json) {
        return new FallbackRunOrchestrator(runs, json);
    }
}

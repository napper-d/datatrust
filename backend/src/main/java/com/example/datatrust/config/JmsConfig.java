package com.example.datatrust.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.jms.annotation.EnableJms;

/**
 * JMS 配置。
 *
 * <p>本地默认使用内嵌 ActiveMQ（{@code vm://}）；docker profile 通过
 * {@code DATATRUST_BROKER_URL=tcp://activemq:61616} 切换。
 *
 * <p>本项目不使用 JTA：先在本地事务中写入 {@code test_run}，提交后再投递消息。
 * 取舍见 {@code docs/decisions/ADR-0001-jms-over-jta.md}。
 */
@Configuration
@EnableJms
public class JmsConfig {
}

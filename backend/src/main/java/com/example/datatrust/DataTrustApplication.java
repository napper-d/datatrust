package com.example.datatrust;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.neo4j.Neo4jAutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

// Neo4j 连接由 executor/neo4j/Neo4jConnections 按 engine_profile 懒创建，
// 不使用 Spring Boot 的全局 spring.neo4j.* 自动配置。
@SpringBootApplication(exclude = Neo4jAutoConfiguration.class)
@ConfigurationPropertiesScan
public class DataTrustApplication {

    public static void main(String[] args) {
        SpringApplication.run(DataTrustApplication.class, args);
    }
}

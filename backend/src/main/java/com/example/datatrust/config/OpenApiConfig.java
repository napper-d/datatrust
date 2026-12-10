package com.example.datatrust.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI 元数据。控制器通过注解补充细节，见 {@code docs/contracts.md}。
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI dataTrustOpenApi() {
        return new OpenAPI().info(new Info()
                .title("DataTrust API")
                .version("v0.1")
                .description("跨引擎查询一致性与数据可靠性测试平台"));
    }
}

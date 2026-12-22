package com.example.datatrust.agent;

import static org.assertj.core.api.Assertions.*;
import static com.example.datatrust.agent.PlatformAssistant.View.*;

import com.example.datatrust.gate.AcceptanceService;
import com.example.datatrust.suite.*;
import com.example.datatrust.web.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Transactional
@Testcontainers(disabledWithoutDocker=true)
class PlatformAssistantTest {
    @Container static final PostgreSQLContainer<?> POSTGRES=new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username",POSTGRES::getUsername);
        registry.add("spring.datasource.password",POSTGRES::getPassword);
    }

    @Autowired SuiteImportService suites;
    @Autowired TestRunRepository runs;
    @Autowired PlatformAssistant assistant;
    @Autowired PlatformLaunch launch;
    @Autowired AcceptanceService acceptance;
    @Autowired ObjectMapper json;

    @BeforeEach void setup() { suites.importPack("movie-dw"); }

    private PlatformAssistant.Panel ask(PlatformAssistant.View view,String prompt,String params) {
        return assistant.answer(new PlatformAssistant.Task(view,"movie-dw","","",launch.object(params),0L,"",""),
                null,prompt,AgentProgress.NONE);
    }

    @Test void readOnlyAndMissingBaselineCannotStartRuns() {
        assertThat(ask(CATALOG,"列出套件","{}").text()).contains("17","33","19","24");
        assertThat(ask(REPORT,"最近整套验收","{}").text()).contains("暂无");
        var refused=ask(PREPARE,"只读检查 B05","{\"keyword\":\"Batman\"}");
        assertThat(refused.confirmation()).isNull();
        assertThat(refused.text()).contains("Batman","已停止");
        assertThat(ask(PREPARE,"B05 不要执行","{}").confirmation()).isNull();
        assertThat(ask(PREPARE,"执行 B05 和 B06","{}").confirmation()).isNull();
        assertThat(ask(PREPARE,"执行 B99","{}").confirmation()).isNull();
        assertThat(ask(SIMULATE,"推演门禁","{}").tables().getFirst().rows())
                .extracting(row -> row.get(1)).containsExactly("PASS","WARN","BLOCK","BLOCK","BLOCK");
        assertThat(runs.count()).isZero();
    }

    @Test void fullSuitePreflightOnlyCreatesOnceAfterConfirmation() {
        var p=ask(PREPARE,"启动整套验收，不要创建替代的动态计划","{}");
        assertThat(p.confirmation()).isNotNull();
        assertThat(p.tables().getFirst().rows()).hasSize(33);
        assertThat(runs.count()).isZero();
        long id=launch.confirm(p.confirmation());
        assertThatThrownBy(() -> launch.confirm(p.confirmation())).isInstanceOf(ApiException.class);
        assertThat(runs.count()).isOne();
        assertThat(runs.findById(id).orElseThrow().getTotalCases()).isEqualTo(17);
        assertThat(ask(RESULTS,"最近验收","{}").runId()).isEqualTo(id);
    }

    @Test void registeredVariantStaysSeparateFromFullGateAndCanonicalDefinition() throws Exception {
        var p=ask(PREPARE,"复测 B03 季度","{\"variant\":\"quarter\",\"year\":2010}");
        long id=launch.confirm(p.confirmation());
        var record=runs.findById(id).orElseThrow();
        assertThat(record.getTotalCases()).isOne();
        assertThat(json.readTree(record.getFocusedDefinition()).path("golden").asText()).endsWith("quarter.json");
        assertThat(assistant.report(id).contract().at("/params/granularity").asText()).isEqualTo("quarter");
        assertThat(ask(CONTRACT,"B03 默认参数","{}").tables().getFirst().rows().getFirst().get(2)).contains("month");
        assertThat(ask(REPORT,"最近整套验收","{}").runId()).isNull();
        assertThatThrownBy(() -> acceptance.onRunFinished(id)).isInstanceOf(ApiException.class);
    }
}

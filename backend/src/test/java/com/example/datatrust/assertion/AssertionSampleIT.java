package com.example.datatrust.assertion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.config.EnvPlaceholders;
import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.config.PackLocator;
import com.example.datatrust.config.PackProperties;
import com.example.datatrust.executor.jdbc.JdbcConnections;
import com.example.datatrust.testsupport.PackFacts;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.core.env.StandardEnvironment;

/**
 * 手动运行 {@code mvn -f backend/pom.xml -Dtest=AssertionSampleIT test}。
 * 只读连接现有抽样库 {@code movie_dw_sample}，核对 24 条规则全部 PASS；不建表、不写库。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AssertionSampleIT {

    private final Path pack = Path.of("../packs/movie-dw");
    private JdbcConnections connections;

    @BeforeAll
    void openSample() throws Exception {
        var config = new ObjectMapper(new YAMLFactory())
                .readTree(pack.resolve("engines/postgres.yaml").toFile()).required("engine");
        var json = new ObjectMapper();
        var profile = new EngineProfile();
        profile.setName("postgres");
        profile.setType("JDBC");
        profile.setLanguage("SQL");
        profile.setEnabled(true);
        profile.setConfig(json.writeValueAsString(Map.of(
                "url", config.required("url").asText(),
                "username", config.required("username").asText(),
                "passwordRef", config.required("password").asText(),
                "timeoutMs", config.required("timeoutMs").asInt(),
                "maxRows", config.required("maxRows").asInt())));
        var profiles = mock(EngineProfileRepository.class);
        when(profiles.findByName("postgres")).thenReturn(Optional.of(profile));
        connections = new JdbcConnections(profiles, json, new EnvPlaceholders(new StandardEnvironment()),
                new ExecutorProperties(60_000, 10_000));
    }

    @AfterAll
    void closePool() {
        if (connections != null) {
            connections.close();
        }
    }

    @Test
    void allRulesPassOnTheSampleDatabase() {
        int expectedRules = PackFacts.movieDw().ruleCount();
        var loader = new RulePackLoader(new PackLocator(new PackProperties(pack.getParent().toString())));
        var rules = loader.load("movie-dw");
        assertThat(rules).hasSize(expectedRules);
        var executor = new AssertionExecutor(connections, new ExecutorProperties(60_000, 10_000));
        var outcomes = executor.execute(rules);

        assertThat(outcomes).hasSize(expectedRules);
        for (var outcome : outcomes) {
            System.out.printf("scope=sample rule=%s status=%s rows=%d observed=%d threshold=%s%n",
                    outcome.rule().id(), outcome.status(), outcome.sampleSize(), outcome.observed(),
                    outcome.threshold());
        }
        assertThat(outcomes).allSatisfy(outcome -> {
            assertThat(outcome.sampleSize()).as("%s 没有样本", outcome.rule().id()).isPositive();
            assertThat(outcome.status()).as("%s: %s", outcome.rule().id(), outcome.evidence().get("message"))
                    .isEqualTo("PASS");
            assertThat(outcome.evidence()).containsEntry("scope", "sample");
        });
    }
}

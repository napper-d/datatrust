package com.example.datatrust.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.datatrust.config.PackLocator;
import com.example.datatrust.config.PackProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 寮曟搸娉ㄥ唽锛氫粠 pack 璇诲彇銆佹牎楠屻€佸箓绛?upsert銆佷笉钀藉瘑鐮併€? *
 * <p>鐢ㄤ复鏃剁洰褰曟瀯閫?pack锛屼笉渚濊禆浠撳簱閲岀殑鐪熷疄閰嶇疆锛屼篃涓嶉渶瑕?Docker銆? */
class EngineRegistryTest {

    @TempDir
    Path root;

    private EngineProfileRepository repository() {
        EngineProfileRepository repository = mock(EngineProfileRepository.class);
        when(repository.findByName(any())).thenReturn(Optional.empty());
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        return repository;
    }

    private EngineRegistry registry(EngineProfileRepository repository) {
        PackLocator locator = new PackLocator(new PackProperties(root.toString()));
        return new EngineRegistry(locator, repository, new ObjectMapper());
    }

    private void writePack(String packId, String engineFile, String yaml) throws IOException {
        Path dir = root.resolve(packId);
        Files.createDirectories(dir.resolve("engines"));
        Files.writeString(dir.resolve("suite.yaml"), "suite:\n  id: " + packId + "\n");
        Files.writeString(dir.resolve("engines").resolve(engineFile), yaml);
    }

    @Test
    void registersEngineAndKeepsPasswordAsPlaceholder() throws IOException {
        writePack("demo", "postgres.yaml", """
                engine:
                  name: postgres
                  type: POSTGRES
                  language: SQL
                  dataset: movie_dw
                  url: jdbc:postgresql://localhost:5432/movie_dw
                  username: datatrust
                  password: ${POSTGRES_PASSWORD}
                  readOnly: true
                  timeoutMs: 60000
                  maxRows: 10000
                  owner: M2
                """);
        EngineProfileRepository repository = repository();

        EngineRegistry.RegistrationReport report = registry(repository).register(List.of(root.resolve("demo")));

        assertThat(report.created()).isEqualTo(1);
        assertThat(report.problems()).isEmpty();
        EngineProfile saved = capture(repository, "postgres");
        assertThat(saved.getType()).isEqualTo("POSTGRES");
        assertThat(saved.getLanguage()).isEqualTo("SQL");
        assertThat(saved.isEnabled()).isTrue();
        assertThat(saved.getConfig())
                .contains("\"passwordRef\":\"${POSTGRES_PASSWORD}\"")
                .contains("\"readOnly\":true")
                .doesNotContain("datatrust123");
    }

    @Test
    void acceptsNewEngineTypeWithoutCodeChanges() throws IOException {
        writePack("demo", "mysql.yaml", """
                engine:
                  name: mysql
                  type: mysql
                  language: sql
                  url: jdbc:mysql://localhost/db
                  username: reader
                  password: ${MYSQL_PASSWORD}
                  readOnly: true
                """);
        EngineProfileRepository repository = repository();

        EngineRegistry.RegistrationReport report = registry(repository).register(List.of(root.resolve("demo")));

        assertThat(report.created()).isEqualTo(1);
        assertThat(report.problems()).isEmpty();
        EngineProfile saved = capture(repository, "mysql");
        assertThat(saved.getType()).isEqualTo("MYSQL");
        assertThat(saved.getLanguage()).isEqualTo("SQL");
    }

    @Test
    void rejectsWritableOrIncompleteEngine() throws IOException {
        writePack("demo", "bad.yaml", """
                engine:
                  name: bad
                  language: SQL
                  url: jdbc:mysql://localhost/db
                  readOnly: true
                """);
        writePack("demo", "writable.yaml", """
                engine:
                  name: writable
                  type: POSTGRES
                  language: SQL
                  url: jdbc:postgresql://localhost/db
                  readOnly: false
                """);
        EngineProfileRepository repository = repository();

        EngineRegistry.RegistrationReport report = registry(repository).register(List.of(root.resolve("demo")));

        assertThat(report.created()).isZero();
        assertThat(report.skipped()).isEqualTo(2);
        assertThat(report.problems()).hasSize(2);
        verify(repository, never()).save(any());
    }

    @Test
    void updatesExistingRowInsteadOfCreatingANewOne() throws IOException {
        writePack("demo", "neo4j.yaml", """
                engine:
                  name: neo4j
                  type: NEO4J
                  language: CYPHER
                  dataset: movie_dw
                  uri: bolt://localhost:7687
                  password: ${NEO4J_PASSWORD}
                  readOnly: true
                """);
        EngineProfileRepository repository = mock(EngineProfileRepository.class);
        EngineProfile existing = new EngineProfile();
        existing.setId(42L);
        existing.setName("neo4j");
        existing.setType("NEO4J");
        existing.setLanguage("CYPHER");
        when(repository.findByName("neo4j")).thenReturn(Optional.of(existing));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        EngineRegistry.RegistrationReport report = registry(repository).register(List.of(root.resolve("demo")));

        assertThat(report.created()).isZero();
        assertThat(report.updated()).isEqualTo(1);
        assertThat(existing.getId()).isEqualTo(42L);
        assertThat(existing.getConfig()).contains("\"uri\":\"bolt://localhost:7687\"");
    }

    private static EngineProfile capture(EngineProfileRepository repository, String name) {
        org.mockito.ArgumentCaptor<EngineProfile> captor =
                org.mockito.ArgumentCaptor.forClass(EngineProfile.class);
        verify(repository).save(captor.capture());
        EngineProfile saved = captor.getValue();
        assertThat(saved.getName()).isEqualTo(name);
        return saved;
    }
}

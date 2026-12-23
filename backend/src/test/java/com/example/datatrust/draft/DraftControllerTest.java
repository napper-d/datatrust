package com.example.datatrust.draft;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.example.datatrust.web.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DraftControllerTest {
    private static final String SQL = "SELECT count(DISTINCT e.entity_id) AS n FROM public.entity e LIMIT 1";
    private static final String CYPHER = "MATCH (e:Entity) RETURN count(DISTINCT e.entity_id) AS n LIMIT 1";
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = mock(HttpClient.class);
    private final NativeCatalog catalog = mock(NativeCatalog.class);
    private final DraftController controller = new DraftController(catalog, new DraftModel("test", "model", http), json);
    private final NativeCatalog.Schema schema = new NativeCatalog.Schema(
            Map.of("entity", Set.of("entity_id"), "node:Entity", Set.of("entity_id")), List.of(), List.of());

    private DraftController.Input input(String... engines) {
        return new DraftController.Input("作品总数", List.of(engines));
    }

    @SuppressWarnings("unchecked")
    private void reply(String content) throws Exception {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(json.writeValueAsString(Map.of("choices",
                List.of(Map.of("finish_reason", "stop", "message", Map.of("content", content))))));
        when(http.send(any(), any(HttpResponse.BodyHandler.class))).thenReturn(response);
        when(catalog.inspect(anyString())).thenReturn(schema);
    }

    private String candidate(Map<String,String> queries) throws Exception {
        return json.writeValueAsString(new ContractDraft.Candidate("作品总数", List.of("n"), List.of(), queries));
    }

    @Test
    void oneCallAndOnlyReviewedFiles() throws Exception {
        var queries = Map.of("postgres", SQL, "hive", SQL.replace("public.", "movie_dw."), "neo4j", CYPHER);
        reply(candidate(queries));
        var response = controller.download(input("postgres", "hive", "neo4j"));
        verify(http).send(any(), any());
        queries.forEach((engine, query) -> verify(catalog).explain(engine, query));
        var files = new HashMap<String,String>();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(response.getBody()))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry())
                files.put(entry.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8));
        }
        var yaml = files.get("suite.yaml");
        String id = yaml.lines().filter(l -> l.contains("queryId:")).findFirst().orElseThrow().split(": ")[1];
        assertThat(id).matches("A[0-9A-F]{12}");
        assertThat(yaml).contains("tables: [\"entity\"]", "output: [\"n\"]", "key: []", "golden: golden/"+id+".json");
        assertThat(files).containsOnlyKeys("suite.yaml","README.md","queries/postgres/"+id+".sql",
                "queries/hive/"+id+".sql","queries/neo4j/"+id+".cypher");
    }

    @Test
    void disabledBeforeAccessingMetadata() {
        var offline = new DraftController(catalog, new DraftModel("", "model", http), json);
        assertThat(offline.status().get("enabled")).isFalse();
        assertThatThrownBy(() -> offline.download(input("postgres"))).hasMessageContaining("未配置");
        verifyNoInteractions(catalog, http);
    }

    @Test
    void rejectsUnknownAndDuplicateEngines() {
        for (var request : List.of(input(),input("other"),input("postgres","postgres")))
            assertThatThrownBy(() -> controller.download(request)).isInstanceOf(ApiException.class);
        verifyNoInteractions(catalog, http);
    }

    @Test
    void timeoutIsSanitizedAndNotRetried() throws Exception {
        when(catalog.inspect("postgres")).thenReturn(schema);
        when(http.send(any(), any())).thenThrow(new HttpTimeoutException("private detail"));
        assertThatThrownBy(() -> controller.download(input("postgres")))
                .hasMessageContaining("超时").hasMessageNotContaining("private detail");
        verify(http).send(any(), any());
        verify(catalog, never()).explain(any(), any());
    }

    @Test
    void rejectsMalformedOrUnexpectedOutput() throws Exception {
        String valid = candidate(Map.of("postgres",SQL));
        for (var content : List.of("markdown"+valid,valid+" {}",valid.replace("{\"title\"", "{\"title\":\"x\",\"title\""),
                valid.replace("\"keys\":[]", "\"keys\":[],\"golden\":[]"),valid.replace("[\"n\"]","[1]"),
                candidate(Map.of("hive",SQL)),candidate(Map.of("postgres",SQL,"neo4j",CYPHER)))) {
            reply(content);
            assertThatThrownBy(() -> controller.download(input("postgres"))).isInstanceOf(ApiException.class);
        }
        verify(catalog, never()).explain(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"; DELETE FROM public.entity", " UNION SELECT 1", " --comment", " OFFSET 1"})
    void refusesTails(String suffix) throws Exception {
        reply(candidate(Map.of("postgres",SQL+suffix)));
        assertThatThrownBy(() -> controller.download(input("postgres"))).isInstanceOf(ApiException.class);
        verify(catalog, never()).explain(any(), any());
    }

    @Test
    void allWhiteListsPrecedeAnyExplain() throws Exception {
        for (String bad : List.of(CYPHER.replace("entity_id","secret"), CYPHER.replace("Entity","Other"),
                CYPHER.replace("RETURN","DELETE e RETURN"), CYPHER.replace("LIMIT 1",""), CYPHER+"000",
                CYPHER.replace("AS n","AS other"), CYPHER.replace("count","danger"))) {
            reply(candidate(Map.of("postgres",SQL,"neo4j",bad)));
            assertThatThrownBy(() -> controller.download(input("postgres","neo4j"))).isInstanceOf(ApiException.class);
        }
        verify(catalog, never()).explain(any(),any());
    }

    @Test
    void rejectsMissingOrderOrOversizedLimit() {
        String ordered = "SELECT e.entity_id AS id FROM public.entity e ORDER BY id LIMIT 500";
        var names = List.of("id");
        assertThat(new NativeGuard("postgres",schema,ordered).check(names,names)).containsExactly("entity");
        for (String bad : List.of(ordered.replace("500","501"), ordered.replace("ORDER BY id",""),
                ordered.replace("public","private"), ordered.replace("e.entity_id","e.hidden")))
            assertThatThrownBy(() -> new NativeGuard("postgres",schema,bad).check(names,names))
                    .isInstanceOf(ApiException.class);
    }

    @Test
    void failedPreflightStopsDownload() throws Exception {
        reply(candidate(Map.of("postgres",SQL)));
        doThrow(ContractDraft.invalid("EXPLAIN")).when(catalog).explain("postgres",SQL);
        assertThatThrownBy(() -> controller.download(input("postgres"))).hasMessage("EXPLAIN");
    }
}

package com.example.datatrust.observation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.datatrust.web.dto.ObservationImportResult;
import com.example.datatrust.web.dto.ObservationView;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ObservationServiceTest {

    private final ObjectMapper json = new ObjectMapper();
    private ObservationRepository repository;
    private ObservationService service;

    @BeforeEach
    void setUp() {
        repository = mock(ObservationRepository.class);
        service = new ObservationService(repository, json);
    }

    private static Observation row(long id, String source, String metrics) {
        Observation observation = new Observation();
        observation.setId(id);
        observation.setSource(source);
        observation.setMetrics(metrics);
        observation.setCreatedAt(Instant.parse("2026-12-17T08:00:00Z"));
        return observation;
    }

    @Test
    void importsBenchSummaryCsvIntoNormalizedObservationMetrics() {
        String csv = """
                engine,query_id,median_ms,min_ms,max_ms,rows,status
                distributed,B01,612.854,595.735,656.992,120,ok
                sqlite-reference,B01,1.661,1.633,1.850,120,ok
                """;

        ObservationImportResult result = service.importSummaryCsv(csv, null, 42L);

        assertThat(result.imported()).isEqualTo(2);
        assertThat(result.source()).isEqualTo("summary.csv");
        assertThat(result.runId()).isEqualTo(42L);
        ArgumentCaptor<Observation> captor = ArgumentCaptor.forClass(Observation.class);
        verify(repository, org.mockito.Mockito.times(2)).save(captor.capture());
        Observation first = captor.getAllValues().get(0);
        assertThat(first.getRunId()).isEqualTo(42L);
        assertThat(first.getSource()).isEqualTo("summary.csv");
        JsonNode metrics = json.valueToTree(first);
        assertThat(metrics.path("source").asText()).isEqualTo("summary.csv");
        JsonNode values = readJson(first.getMetrics());
        assertThat(values.path("engine").asText()).isEqualTo("distributed");
        assertThat(values.path("caseId").asText()).isEqualTo("B01");
        assertThat(values.path("medianMs").asDouble()).isEqualTo(612.854);
        assertThat(values.path("rows").asInt()).isEqualTo(120);
        assertThat(values.path("status").asText()).isEqualTo("ok");
    }

    @Test
    void compareFiltersByEngineAndCaseAcrossHistoricalObservations() {
        when(repository.findAll(org.mockito.ArgumentMatchers.any(org.springframework.data.domain.Sort.class)))
                .thenReturn(List.of(
                        row(1L, "summary.csv", "{\"engine\":\"distributed\",\"caseId\":\"B01\",\"medianMs\":612.854}"),
                        row(2L, "summary.csv", "{\"engine\":\"sqlite-reference\",\"caseId\":\"B01\",\"medianMs\":1.661}"),
                        row(3L, "summary.csv", "{\"engine\":\"distributed\",\"caseId\":\"B02\",\"medianMs\":845.38}")));

        List<ObservationView> filtered = service.compare(null, "distributed", "B01");

        assertThat(filtered).hasSize(1);
        assertThat(filtered.get(0).id()).isEqualTo(1L);
        assertThat(filtered.get(0).metrics().path("medianMs").asDouble()).isEqualTo(612.854);
        assertThat(service.compare(null, null, null)).hasSize(3);
    }

    @Test
    void rejectsCsvWithoutRequiredColumnsOrWithMalformedNumbers() {
        assertThatThrownBy(() -> service.importSummaryCsv("engine,rows\nhive,1\n", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("engine 与 query_id");
        assertThatThrownBy(() -> service.importSummaryCsv(
                "engine,query_id,median_ms\nhive,B01,not-a-number\n", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("medianMs");
        assertThatThrownBy(() -> service.importSummaryCsv("   ", null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void csvLineParserHandlesQuotesAndCommasInsideQuotes() {
        assertThat(ObservationService.splitCsvLine("a,\"b,c\",\"d\"\"e\"")).containsExactly("a", "b,c", "d\"e");
    }

    private JsonNode readJson(String raw) {
        try {
            return json.readTree(raw);
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }
}

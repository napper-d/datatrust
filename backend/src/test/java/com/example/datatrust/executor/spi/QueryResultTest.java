package com.example.datatrust.executor.spi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class QueryResultTest {

    @Test
    void defaultsToLiveWhenEvidenceSourceIsNotProvided() {
        QueryResult result = new QueryResult(List.of("year"), List.of(List.of(1900)), 3L, false);

        assertThat(result.evidenceSource()).isEqualTo(EvidenceSource.LIVE);
        assertThat(result.isRecorded()).isFalse();
        assertThat(result.isSynthetic()).isFalse();
    }

    @Test
    void normalizesEvidenceSourceAndRejectsUnknownValues() {
        QueryResult recorded = new QueryResult(List.of("year"), List.of(), 1L, false, " recorded ");

        assertThat(recorded.evidenceSource()).isEqualTo(EvidenceSource.RECORDED);
        assertThat(recorded.isRecorded()).isTrue();
        assertThatThrownBy(() -> new QueryResult(List.of("year"), List.of(), 1L, false, "FAKE"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("evidenceSource");
    }
}

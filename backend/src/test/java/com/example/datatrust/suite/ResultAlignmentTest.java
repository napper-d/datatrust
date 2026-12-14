package com.example.datatrust.suite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.datatrust.executor.spi.QueryResult;
import java.util.List;
import org.junit.jupiter.api.Test;

class ResultAlignmentTest {

    @Test
    void reordersColumnsToTheContractOrder() {
        QueryResult result = new QueryResult(
                List.of("entity_count", "year"),
                List.of(List.of(1, 1900), List.of(2, 1901)),
                1L, false);

        List<List<Object>> aligned = ResultAlignment.align(List.of("year", "entity_count"), result);

        assertThat(aligned).containsExactly(List.of(1900, 1), List.of(1901, 2));
    }

    @Test
    void ignoresColumnNameCaseAndSurroundingSpaces() {
        QueryResult result = new QueryResult(
                List.of(" YEAR ", "Entity_Count"),
                List.of(List.of(1900, 1)),
                1L, false);

        assertThat(ResultAlignment.align(List.of("year", "entity_count"), result))
                .containsExactly(List.of(1900, 1));
    }

    @Test
    void rejectsMissingOrExtraColumns() {
        QueryResult missing = new QueryResult(List.of("year"), List.of(List.of(1900)), 1L, false);
        QueryResult extra = new QueryResult(List.of("year", "entity_count", "note"),
                List.of(List.of(1900, 1, "x")), 1L, false);

        assertThatThrownBy(() -> ResultAlignment.align(List.of("year", "entity_count"), missing))
                .isInstanceOf(ColumnMismatchException.class)
                .hasMessageContaining("entity_count");
        assertThatThrownBy(() -> ResultAlignment.align(List.of("year", "entity_count"), extra))
                .isInstanceOf(ColumnMismatchException.class)
                .hasMessageContaining("note");
    }

    @Test
    void padsShortRowsWithNullInsteadOfFailing() {
        QueryResult result = new QueryResult(List.of("year", "entity_count"),
                List.of(java.util.Arrays.asList(1900, null)), 1L, false);

        assertThat(ResultAlignment.align(List.of("year", "entity_count"), result))
                .containsExactly(java.util.Arrays.asList(1900, null));
    }
}

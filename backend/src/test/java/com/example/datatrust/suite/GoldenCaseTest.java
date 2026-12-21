package com.example.datatrust.suite;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class GoldenCaseTest {
    @Test
    void readsExplicitNullWithoutLosingTheKeyOrAllowingMutation() throws Exception {
        var golden = new ObjectMapper().readValue(
                Path.of("../packs/movie-dw/golden/B06.json").toFile(), GoldenCase.class);
        assertThat(golden.params()).containsEntry("person_id", null);
        assertThatThrownBy(() -> golden.params().put("person_id", "other"))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}

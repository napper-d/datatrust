package com.example.datatrust.executor.neo4j;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GraphNormalizerTest {
    @Test
    void keepsNullsNumericTypesAndOrderedCompactJson() {
        assertThat(GraphNormalizer.cell(null)).isNull();
        assertThat(GraphNormalizer.cell(1L)).isEqualTo(1L);
        assertThat(GraphNormalizer.cell(List.of("剧情", "冒险", "科幻"))).isEqualTo("[\"剧情\",\"冒险\",\"科幻\"]");
        assertThat(GraphNormalizer.cell(Map.of("b", List.of(), "a", Arrays.asList(null, "A"))))
                .isEqualTo("{\"a\":[null,\"A\"],\"b\":[]}");
    }
}

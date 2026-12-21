package com.example.datatrust.lineage;

import static com.example.datatrust.lineage.LineageEdgeKind.COVERS;
import static com.example.datatrust.lineage.LineageNodeKind.CONTRACT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LineageGraphTest {
    private final LineageGraph graph = new LineageGraph();

    @BeforeEach
    void buildDiamondWithCycle() {
        for (String name : new String[]{"A", "B", "C", "D"}) {
            graph.node(CONTRACT, name, name + "\"]\nX --> Y", Map.of());
        }
        graph.link("contract:A", COVERS, "contract:B");
        graph.link("contract:A", COVERS, "contract:B");
        graph.link("contract:A", COVERS, "contract:C");
        graph.link("contract:B", COVERS, "contract:D");
        graph.link("contract:C", COVERS, "contract:D");
        graph.link("contract:D", COVERS, "contract:A");
    }

    @Test
    void cyclesAndMultiplePathsDoNotDuplicateNodes() {
        var result = assertTimeoutPreemptively(Duration.ofSeconds(1), () -> graph.impact("contract:A", 2));
        assertThat(result.nodes()).extracting(LineageNodeView::key)
                .containsExactly("contract:B", "contract:C", "contract:D");
        assertThat(result.edges()).hasSize(5);
        assertThat(result.truncated()).isFalse();
    }

    @Test
    void truncatesOnlyWhenUnseenDownstreamNodesRemain() {
        assertThat(graph.impact("contract:A", 0).nodes()).isEmpty();
        assertThat(graph.impact("contract:A", 1).truncated()).isTrue();
        assertThat(graph.impact("contract:A", 1).edges()).hasSize(2);
        assertThat(graph.impact("unknown", 1).truncated()).isFalse();
        assertThat(graph.impact("contract:A", -1)).isEqualTo(graph.impact("contract:A", 6));
    }

    @Test
    void exportEscapesLabelsAndKeepsStableIds() {
        assertThat(graph.mermaid()).startsWith("flowchart LR").contains("n0 -->|COVERS| n1", "#quot;")
                .doesNotContain("\nX -->").isEqualTo(graph.mermaid());
    }
}

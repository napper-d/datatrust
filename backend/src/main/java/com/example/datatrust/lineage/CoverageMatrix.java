package com.example.datatrust.lineage;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 契约 × 引擎的覆盖矩阵。
 *
 * @param contracts 契约 ID，例如 B01–S03
 * @param engines   引擎 ID，例如 postgres / hive / neo4j
 * @param cells     contractId → engineId → 格子
 */
public record CoverageMatrix(
        @Schema(description = "矩阵的行，按契约 ID 排列")
        List<String> contracts,
        @Schema(description = "矩阵的列，按套件中的引擎声明顺序去重")
        List<String> engines,
        @Schema(description = "先按契约 ID 再按引擎名取格子，例如 cells.B05.neo4j")
        Map<String, Map<String, CoverageCell>> cells
) {

    public CoverageMatrix {
        contracts = List.copyOf(contracts);
        engines = List.copyOf(engines);
        Map<String, Map<String, CoverageCell>> copied = new LinkedHashMap<>();
        cells.forEach((contract, row) -> copied.put(contract, Collections.unmodifiableMap(new LinkedHashMap<>(row))));
        cells = Collections.unmodifiableMap(copied);
    }
}

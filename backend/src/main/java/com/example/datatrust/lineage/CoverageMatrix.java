package com.example.datatrust.lineage;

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
        List<String> contracts,
        List<String> engines,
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

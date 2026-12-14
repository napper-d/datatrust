package com.example.datatrust.executor.spi;

import java.util.Locale;
import java.util.Set;

/**
 * 证据来源标记。运行结果必须能说明「这条数据是现场跑的、回放的、还是合成的」。
 *
 * <ul>
 *   <li>{@link #LIVE}：执行器现场连库执行；</li>
 *   <li>{@link #RECORDED}：回放 {@code fixtures/recorded/} 里的历史结果；</li>
 *   <li>{@link #SYNTHETIC}：人工构造的假数据，只能用于开发，不得进入验收运行。</li>
 * </ul>
 *
 * <p>用字符串而不是枚举，是为了让 {@code test_result.evidence_source}、
 * REST DTO 与执行器 SPI 三处保持同一套词表，不必互相转换。
 */
public final class EvidenceSource {

    public static final String LIVE = "LIVE";
    public static final String RECORDED = "RECORDED";
    public static final String SYNTHETIC = "SYNTHETIC";

    private static final Set<String> ALL = Set.of(LIVE, RECORDED, SYNTHETIC);

    private EvidenceSource() {
    }

    /** 归一化：空白视为 {@link #LIVE}；取值非法直接报错，避免脏标记静默入库。 */
    public static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return LIVE;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (!ALL.contains(normalized)) {
            throw new IllegalArgumentException("非法 evidenceSource：" + raw + "（允许 LIVE / RECORDED / SYNTHETIC）");
        }
        return normalized;
    }
}

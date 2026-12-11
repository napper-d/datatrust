package com.example.datatrust.gate;

import java.util.List;

/**
 * Gate 判定结果。{@code score} 与 {@code label} 只用于展示，不参与判定。
 */
public record GateOutcome(
        GateDecision decision,
        int score,
        String label,
        List<GateReason> reasons
) {
}

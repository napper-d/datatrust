package com.example.datatrust.web.dto;

/**
 * 触发一次 Gate 评估。{@code runId} 必填。
 */
public record EvaluateGateRequest(Long runId) {
}

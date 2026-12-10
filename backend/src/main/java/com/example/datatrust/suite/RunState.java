package com.example.datatrust.suite;

/**
 * 运行状态。与 {@code test_run.status} 的取值保持一致。
 */
public enum RunState {
    PENDING,
    RUNNING,
    SUCCESS,
    FAILED,
    CANCELLED
}

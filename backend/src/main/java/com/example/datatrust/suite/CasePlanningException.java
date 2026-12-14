package com.example.datatrust.suite;

/**
 * 无法为某条「用例 × 引擎」组装执行计划。原因通常是实现文件缺失或 golden 不可用。
 *
 * <p>这是可预期的运行期问题：编排层应把该单元记为 {@code ERROR}，而不是让整个运行崩掉。
 */
public class CasePlanningException extends RuntimeException {

    public CasePlanningException(String message) {
        super(message);
    }

    public CasePlanningException(String message, Throwable cause) {
        super(message, cause);
    }
}

package com.example.datatrust.suite;

/**
 * 异步运行编排。M3 的实现入口；M1 的 Controller 只依赖本接口。
 *
 * <p>实现约束：
 * <ul>
 *   <li>{@link #submit(long)} 必须幂等：同一 runId 重复调用不重复执行。</li>
 *   <li>单条用例 {@code ERROR} 不改变整体 {@code SUCCESS}。</li>
 *   <li>{@link #cancel(long)} 后 5 秒内状态变为 {@code CANCELLED}。</li>
 * </ul>
 */
public interface RunOrchestrator {

    void submit(long runId);

    void cancel(long runId);

    RunProgress progress(long runId);
}

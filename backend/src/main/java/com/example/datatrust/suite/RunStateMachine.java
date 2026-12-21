package com.example.datatrust.suite;

/**
 * 运行状态机的唯一流转定义：PENDING → RUNNING → SUCCESS / FAILED / CANCELLED。
 *
 * <p>PENDING 可以直接 FAILED（投递失败）或 CANCELLED（还没执行就取消）；
 * RUNNING 可以取消或失败。终态不能再变，任何不在表里的流转都抛
 * {@link IllegalRunTransitionException}。
 */
final class RunStateMachine {

    private RunStateMachine() {
    }

    static RunState transition(RunState from, RunState to) {
        if (from == null || to == null || !allowed(from, to)) {
            throw new IllegalRunTransitionException("非法运行状态流转：" + from + " → " + to);
        }
        return to;
    }

    static boolean allowed(RunState from, RunState to) {
        if (from == null || to == null) {
            return false;
        }
        return switch (from) {
            case PENDING -> to == RunState.RUNNING || to == RunState.CANCELLED || to == RunState.FAILED;
            case RUNNING -> to == RunState.SUCCESS || to == RunState.FAILED || to == RunState.CANCELLED;
            case SUCCESS, FAILED, CANCELLED -> false;
        };
    }

    static boolean terminal(RunState state) {
        return state == RunState.SUCCESS || state == RunState.FAILED || state == RunState.CANCELLED;
    }
}

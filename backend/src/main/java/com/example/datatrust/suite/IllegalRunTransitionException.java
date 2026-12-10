package com.example.datatrust.suite;

/**
 * 非法的运行状态流转，例如对已完成的运行再次提交。
 */
public class IllegalRunTransitionException extends RuntimeException {

    public IllegalRunTransitionException(String message) {
        super(message);
    }
}

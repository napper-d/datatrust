package com.example.datatrust.suite;

import java.util.List;

/**
 * 引擎返回的列与契约 {@code output} 不一致。属于实现违约，不是数据差异，因此记 {@code ERROR}。
 */
public class ColumnMismatchException extends RuntimeException {

    private final List<String> expected;
    private final List<String> actual;

    public ColumnMismatchException(List<String> expected, List<String> actual) {
        super("返回列与契约不一致：期望 " + expected + "，实际 " + actual);
        this.expected = List.copyOf(expected);
        this.actual = List.copyOf(actual);
    }

    public List<String> expected() {
        return expected;
    }

    public List<String> actual() {
        return actual;
    }
}

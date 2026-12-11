package com.example.datatrust.suite;

import java.util.List;

/**
 * {@code suite.yaml} 结构或取值不合法。HTTP 400。
 *
 * <p>一次性收集全部问题，避免“改一个、再报一个”。
 */
public class InvalidSuiteException extends RuntimeException {

    private final List<String> problems;

    public InvalidSuiteException(List<String> problems) {
        super("suite.yaml 校验失败：" + String.join("；", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> getProblems() {
        return problems;
    }
}

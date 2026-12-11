package com.example.datatrust.issue;

/**
 * 非法的状态流转。HTTP 409。
 */
public class IllegalIssueTransitionException extends RuntimeException {

    private final String from;
    private final String to;

    public IllegalIssueTransitionException(String from, String to) {
        super("问题状态不能从 " + from + " 变为 " + to);
        this.from = from;
        this.to = to;
    }

    public String getFrom() {
        return from;
    }

    public String getTo() {
        return to;
    }
}

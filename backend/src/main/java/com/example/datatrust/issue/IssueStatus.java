package com.example.datatrust.issue;

import java.util.Locale;
import java.util.Optional;

/**
 * 问题生命周期 4 态，见 {@code docs/contracts.md} §9.5。
 *
 * <p>已合并的旧状态（{@code TRIAGED} / {@code VERIFIED}）和已删除的 {@code WONTFIX}
 * 不再接受；传入时返回空，由服务层转成 400。
 */
public enum IssueStatus {
    OPEN,
    FIXING,
    CLOSED,
    ACCEPTED;

    public static Optional<IssueStatus> parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(valueOf(raw.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}

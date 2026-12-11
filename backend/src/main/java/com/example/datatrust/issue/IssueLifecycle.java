package com.example.datatrust.issue;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 4 态流转规则，见 {@code docs/contracts.md} §9.5。
 *
 * <pre>
 * OPEN ──▶ FIXING ──▶ CLOSED
 *   │          │          │
 *   ├──▶ ACCEPTED ◀───────┘
 *   └◀── 回归再次失败 / 人工重新评估 ──┘
 * </pre>
 *
 * <p>规则集中在这里，自动建单、自动关闭（第二组）也复用同一份定义，避免两套口径。
 */
public final class IssueLifecycle {

    private static final Map<IssueStatus, Set<IssueStatus>> ALLOWED = new EnumMap<>(IssueStatus.class);

    static {
        ALLOWED.put(IssueStatus.OPEN, EnumSet.of(IssueStatus.FIXING, IssueStatus.CLOSED, IssueStatus.ACCEPTED));
        ALLOWED.put(IssueStatus.FIXING, EnumSet.of(IssueStatus.CLOSED, IssueStatus.ACCEPTED));
        // 复测失败重开、豁免后人工重新评估
        ALLOWED.put(IssueStatus.CLOSED, EnumSet.of(IssueStatus.OPEN));
        ALLOWED.put(IssueStatus.ACCEPTED, EnumSet.of(IssueStatus.OPEN));
    }

    private IssueLifecycle() {
    }

    public static boolean canTransition(IssueStatus from, IssueStatus to) {
        return ALLOWED.getOrDefault(from, Set.of()).contains(to);
    }

    /** 非法流转抛 409。同状态视为幂等，由调用方先判断。 */
    public static void requireTransition(IssueStatus from, IssueStatus to) {
        if (!canTransition(from, to)) {
            throw new IllegalIssueTransitionException(from.name(), to.name());
        }
    }

    public static Set<IssueStatus> nextStates(IssueStatus from) {
        return Set.copyOf(ALLOWED.getOrDefault(from, Set.of()));
    }
}

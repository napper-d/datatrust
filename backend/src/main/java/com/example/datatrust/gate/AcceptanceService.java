package com.example.datatrust.gate;

import com.example.datatrust.issue.IssueReconciler;
import com.example.datatrust.web.dto.GateView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 运行收尾的唯一入口：先同步问题台账，再判定 Gate。
 *
 * <p>M3 在编排结束时调用 {@link #onRunFinished(long)} 即可，不需要知道 Gate 与问题台账的内部结构。
 * 顺序固定为“先建单、再判定”，这样 Gate 才能看到本次失败产生的 {@code OPEN} 问题。
 */
@Service
public class AcceptanceService {

    private final IssueReconciler issues;
    private final GateService gates;

    public AcceptanceService(IssueReconciler issues, GateService gates) {
        this.issues = issues;
        this.gates = gates;
    }

    @Transactional
    public GateView onRunFinished(long runId) {
        issues.reconcile(runId);
        return gates.evaluate(runId);
    }
}

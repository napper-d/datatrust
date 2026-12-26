package com.example.datatrust.gate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 纯判定逻辑：输入一次运行的全部证据与策略，输出 PASS / WARN / BLOCK。
 *
 * <p>默认口径（{@code docs/contracts.md} §6，对应随包的 {@code gate.yaml}）：
 * <ul>
 *   <li>任一用例 {@code FAIL} / {@code ERROR} 且未被 {@code ACCEPTED} 豁免 → {@code BLOCK}</li>
 *   <li>任一 {@code CRITICAL} 断言失败 → {@code BLOCK}</li>
 *   <li>用例没有全部执行（{@code SKIPPED} 也不算执行） → {@code BLOCK}（没有证据不等于通过）</li>
 *   <li>{@code SYNTHETIC} 证据 → {@code BLOCK}（不能作为验收依据）</li>
 *   <li>只有已接受豁免、或证据来自 {@code RECORDED} → {@code WARN}</li>
 *   <li>其余 → {@code PASS}</li>
 * </ul>
 *
 * <p>策略开关的语义（全部取自 {@link GatePolicy}）：
 * <ul>
 *   <li>{@code requireAllPass=false}：缺失的实现不再阻断（套件无用例仍阻断）</li>
 *   <li>{@code blockOnCaseFailure=false}：未豁免的失败/执行错误降级为 {@code WARN}</li>
 *   <li>{@code blockOnCriticalAssertion=false}：{@code CRITICAL} 断言失败降级为 {@code WARN}</li>
 *   <li>{@code warnOnAcceptedOnly=false}：已接受豁免不再产生告警</li>
 *   <li>{@code warnOnFixtureOnly=false}：{@code RECORDED} 证据不再产生告警</li>
 *   <li>{@code ignoreSeverity}：列出的断言严重级别失败时完全忽略</li>
 *   <li>{@code SYNTHETIC} 证据始终阻断，不受开关影响</li>
 * </ul>
 */
@Component
public class GateEvaluator {

    public GateOutcome evaluate(GateInput input, GatePolicy policy) {
        GatePolicy effective = policy == null ? GatePolicy.defaults() : policy;
        List<GateReason> reasons = new ArrayList<>();
        boolean blocked = false;
        boolean warned = false;

        // 1. 证据来源：SYNTHETIC 一律阻断，RECORDED 按 warnOnFixtureOnly 降级为 WARN
        Set<String> syntheticEngines = new LinkedHashSet<>();
        Set<String> recordedEngines = new LinkedHashSet<>();
        for (GateInput.CaseResult result : input.results()) {
            if ("SYNTHETIC".equals(result.evidenceSource())) {
                syntheticEngines.add(result.engine());
            } else if ("RECORDED".equals(result.evidenceSource())) {
                recordedEngines.add(result.engine());
            }
        }
        for (String engine : syntheticEngines) {
            blocked = true;
            reasons.add(GateReason.blocker("EVIDENCE_SYNTHETIC",
                    "引擎 " + engine + " 使用了 SYNTHETIC 证据，不能作为验收依据",
                    Map.of("engine", engine)));
        }
        if (effective.warnOnFixtureOnly()) {
            for (String engine : recordedEngines) {
                if (syntheticEngines.contains(engine)) {
                    continue;
                }
                warned = true;
                reasons.add(GateReason.warning("EVIDENCE_RECORDED",
                        "引擎 " + engine + " 的证据来自回放（RECORDED），非现场执行",
                        Map.of("engine", engine)));
            }
        }

        // 2. 用例结果：未豁免的失败按 blockOnCaseFailure 阻断或降级；已接受豁免按 warnOnAcceptedOnly 告警
        for (GateInput.CaseResult result : input.results()) {
            if (!isFailure(result.status())) {
                continue;
            }
            String key = result.caseId() + "|" + result.engine();
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("caseId", result.caseId());
            details.put("engine", result.engine());
            details.put("resultId", result.resultId());

            if (input.acceptedCaseEngines().contains(key)) {
                if (effective.warnOnAcceptedOnly()) {
                    warned = true;
                    reasons.add(GateReason.warning("ACCEPTED_EXEMPTION",
                            result.caseId() + " on " + result.engine() + " 未通过，已被 ACCEPTED 豁免",
                            details));
                }
                continue;
            }
            String code = "ERROR".equals(result.status()) ? "CASE_ERROR" : "CASE_FAILED";
            String message = "ERROR".equals(result.status())
                    ? result.caseId() + " on " + result.engine() + " 执行失败，没有可比较的结果"
                    : result.caseId() + " on " + result.engine() + " 结果与 golden 不一致";
            if (effective.blockOnCaseFailure()) {
                blocked = true;
                reasons.add(GateReason.blocker(code, message, details));
            } else {
                warned = true;
                reasons.add(GateReason.warning(code, message, details));
            }
        }

        // 3. 覆盖率：没有结果的实现视为未验证；SKIPPED 也不算证据；requireAllPass=false 时不阻断
        Set<String> executedUnits = new LinkedHashSet<>();
        input.results().stream()
                .filter(result -> !"SKIPPED".equals(result.status()))
                .forEach(result -> executedUnits.add(result.caseId() + "|" + result.engine()));
        if (input.expectedUnits() <= 0) {
            blocked = true;
            reasons.add(GateReason.blocker("NO_EVIDENCE", "套件没有用例，无法评估", Map.of()));
        } else if (effective.requireAllPass() && executedUnits.size() < input.expectedUnits()) {
            blocked = true;
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("executed", executedUnits.size());
            details.put("expected", input.expectedUnits());
            reasons.add(GateReason.blocker("CASE_NOT_EXECUTED",
                    "还有 " + (input.expectedUnits() - executedUnits.size()) + " 项实现没有执行结果",
                    details));
        }

        // 4. 断言层：忽略列出的严重级别；CRITICAL 按 blockOnCriticalAssertion 阻断或降级；其余降级为 WARN
        for (GateInput.AssertionView assertion : input.assertions()) {
            if (!"FAIL".equals(assertion.status())) {
                continue;
            }
            if (effective.ignores(assertion.severity())) {
                continue;
            }
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("ruleId", assertion.ruleId());
            details.put("ruleType", assertion.ruleType());
            details.put("target", assertion.target());

            if ("CRITICAL".equals(assertion.severity()) && effective.blockOnCriticalAssertion()) {
                blocked = true;
                reasons.add(GateReason.blocker("ASSERTION_CRITICAL_FAILED",
                        "关键断言 " + assertion.ruleId() + " 未通过（" + assertion.target() + "）",
                        details));
            } else if ("CRITICAL".equals(assertion.severity())) {
                warned = true;
                reasons.add(GateReason.warning("ASSERTION_CRITICAL_FAILED",
                        "关键断言 " + assertion.ruleId() + " 未通过（" + assertion.target() + "）",
                        details));
            } else {
                warned = true;
                reasons.add(GateReason.warning("ASSERTION_FAILED",
                        "断言 " + assertion.ruleId() + " 未通过（" + assertion.target() + "）",
                        details));
            }
        }

        GateDecision decision = blocked
                ? GateDecision.BLOCK
                : warned ? GateDecision.WARN : GateDecision.PASS;
        return new GateOutcome(decision, score(input), decision.label(), List.copyOf(reasons));
    }

    /**
     * 展示用质量分：通过的结果与断言占全部证据的比例。
     * 不参与判定，因此可能出现“分数不低但 BLOCK”的情况。
     */
    int score(GateInput input) {
        int units = input.results().size() + input.assertions().size();
        if (units == 0) {
            return 0;
        }
        long passed = input.results().stream().filter(r -> "PASS".equals(r.status())).count()
                + input.assertions().stream().filter(a -> "PASS".equals(a.status())).count();
        return (int) Math.round(100.0 * passed / units);
    }

    private static boolean isFailure(String status) {
        return "FAIL".equals(status) || "ERROR".equals(status);
    }
}

package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentPlan.*;

import com.example.datatrust.compare.ComparisonInput;
import com.example.datatrust.compare.Diff;
import com.example.datatrust.compare.KeyedComparisonEngine;
import com.example.datatrust.compare.CompareOptions;
import com.example.datatrust.compare.ValueEquality;
import com.example.datatrust.executor.spi.EngineType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.HashMap;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
class AgentVerifier {
    record Evidence(EngineType engine, Step step, List<String> columns, List<List<Object>> rows,
                    long elapsedMs, String source, boolean truncated, String error) {
        boolean usable() { return error == null && !truncated && "LIVE".equals(source); }
    }
    record Check(String label, boolean matched, Diff diff) {}
    record Diagnosis(int year, AgentPlan plan, List<Evidence> results, List<String> differentIds) {}
    record Report(List<Evidence> results, List<Check> checks, String verdict, boolean incomplete,
                  List<String> differentKeys, Diagnosis diagnosis) {
        Report withDiagnosis(Diagnosis detail) {
            return new Report(results,checks,verdict,incomplete,differentKeys,detail);
        }
    }

    private final KeyedComparisonEngine comparator;
    AgentVerifier(KeyedComparisonEngine comparator) { this.comparator = comparator; }

    Report verify(AgentPlan plan, List<Evidence> results) {
        var spec = plan.nativeSpec();
        boolean ordered = spec != null && spec.ordered();
        var valid = results.stream().filter(Evidence::usable).toList();
        var checks = new ArrayList<Check>();
        var differentKeys = new TreeSet<String>();
        for (int i = 0; i < valid.size(); i++) {
            var a = valid.get(i);
            for (int j = i + 1; j < valid.size(); j++) {
                var b = valid.get(j);
                if (a.step() != b.step()) continue;
                var keys = spec!=null ? spec.keys() : a.columns().stream().filter(List.of("year","month","entity_id")::contains).toList();
                var options = new CompareOptions(spec!=null || a.columns().contains("avg_rating") ? 1e-6 : 0, !ordered, true, null);
                var comparison = comparator.compare(new ComparisonInput("dynamic", a.columns(), a.rows(), b.rows(), options), keys);
                var changed = differingKeys(a,b,keys,spec!=null);
                if (ordered) {
                    for (int k=0; k<Math.min(a.rows().size(),b.rows().size()); k++) {
                        String left = ValueEquality.keyOf(keys,a.columns(),a.rows().get(k));
                        String right = ValueEquality.keyOf(keys,b.columns(),b.rows().get(k));
                        if (!left.equals(right)) { changed.add(left); changed.add(right); }
                    }
                }
                if (a.step() == Step.MAIN) differentKeys.addAll(changed);
                checks.add(new Check(a.engine() + " ↔ " + b.engine() + (a.step() == Step.MAIN ? " · 主查询" : " · 总数"),
                        comparison.pass() && changed.isEmpty(), comparison.pass() ? null : comparison.diff()));
            }
            if (a.step() == Step.TOTAL) {
                valid.stream().filter(b -> b.engine() == a.engine() && b.step() == Step.MAIN).findFirst()
                        .ifPresent(main -> {
                            int index = main.columns().indexOf(a.columns().getFirst());
                            long sum = main.rows().stream().mapToLong(r -> ((Number)r.get(index)).longValue()).sum();
                            long total = ((Number)a.rows().getFirst().getFirst()).longValue();
                            checks.add(new Check(a.engine() + " · 分组合计 " + sum + " / 总数 " + total, sum == total, null));
                        });
            }
        }
        boolean incomplete = valid.size() != plan.units().size();
        boolean empty = valid.stream().filter(r -> r.step() == Step.MAIN).allMatch(r -> r.rows().isEmpty());
        String verdict;
        if (checks.stream().anyMatch(c -> !c.matched())) verdict = "发现差异";
        else if (valid.isEmpty()) verdict = "证据不足";
        else if (incomplete) verdict = "部分验证";
        else if (empty) verdict = "查询结果为空";
        else if (checks.isEmpty()) verdict = "已执行，未验证";
        else if (spec==null && plan.intent().engines().size() == 1) verdict = "分组合计与总数一致";
        else verdict = "各库观测结果一致";
        return new Report(results, checks, verdict, incomplete,List.copyOf(differentKeys),null);
    }

    static boolean equalNative(Object a, Object b) {
        return ValueEquality.equal(a,b,fractionalType(a) || fractionalType(b) ? 1e-6 : 0);
    }

    private static boolean fractionalType(Object value) {
        return value instanceof Float || value instanceof Double
                || (value instanceof java.math.BigDecimal d && d.scale()>0);
    }

    // All generated steps have a unique grouping key. Preserve exact counts even alongside AVG.
    private Set<String> differingKeys(Evidence a, Evidence b, List<String> keys, boolean nativeMode) {
        Map<String,List<Object>> index = new HashMap<>();
        var changes = new TreeSet<String>();
        for (var row : a.rows()) {
            var key = ValueEquality.keyOf(keys,a.columns(),row);
            if (index.put(key,row) != null) changes.add(key);
        }
        for (var row : b.rows()) {
            String key = ValueEquality.keyOf(keys,b.columns(),row);
            var other = index.remove(key);
            for (int i = 0; i < row.size(); i++) {
                double tolerance = "avg_rating".equals(b.columns().get(i)) ? 1e-6 : 0;
                if (other == null || !(nativeMode ? equalNative(other.get(i),row.get(i))
                        : ValueEquality.equal(other.get(i),row.get(i),tolerance))) {
                    changes.add(key);
                    break;
                }
            }
        }
        changes.addAll(index.keySet());
        return changes;
    }
}

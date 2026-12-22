package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentPlan.*;
import static com.example.datatrust.agent.AgentVerifier.*;
import static com.example.datatrust.agent.NativeReview.*;

import com.example.datatrust.compare.ValueEquality;
import com.example.datatrust.executor.spi.EngineType;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;

/** Local verification and drill-down. Raw values never become model context. */
final class NativeChecks {
    record Repair(EngineType engine, String code, Evidence original, Correction correction, String outcome) {}
    record Assertion(EngineType engine, Rule rule, String status, String observed, List<String> offendingKeys) {}
    record Extra(Unit unit, Evidence evidence) {}
    record Finding(String key, String type, Map<EngineType,Integer> positions, List<String> fields) {}
    record Drill(UUID id, String key, String column, String summary, List<Extra> queries,
                 Map<String,List<EngineType>> membership) {}
    record Result(@JsonUnwrapped Report base, List<Repair> repairs, List<Assertion> assertions,
                  List<Extra> totals, List<Finding> findings, Drill drill) {}

    static Result finish(AgentPlan plan, Report base, List<Repair> repairs, Function<Unit,Evidence> run) {
        var spec = plan.nativeSpec();
        var assertions = new ArrayList<Assertion>();
        var totals = new ArrayList<Extra>();
        for (var evidence : base.results()) {
            for (Rule rule : spec.audit().tests()) {
                if (!evidence.usable()) assertions.add(skip(evidence,rule,"缺少完整现场证据"));
                else if (rule.kind()==Kind.TOTAL) {
                    try {
                        var unit = unit(plan,evidence.engine());
                        var parsed = NativeShape.parse(unit,spec);
                        var total = parsed.shape().total(rule.column(),spec);
                        if (total==null || parsed.checked().limit()!=0) throw new IllegalArgumentException();
                        var result = run.apply(total);
                        totals.add(new Extra(total,result));
                        assertions.add(reconcile(evidence,rule,result));
                    } catch (IllegalArgumentException ex) {
                        assertions.add(skip(evidence,rule,"无法安全生成总量查询"));
                    }
                } else assertions.add(evaluate(evidence,rule,spec.keys()));
            }
        }
        boolean incomplete = base.incomplete() || assertions.stream().anyMatch(a -> a.status().equals("SKIP"));
        boolean failed = assertions.stream().anyMatch(a -> a.status().equals("FAIL"));
        String verdict = base.verdict();
        if (failed) verdict = base.differentKeys().isEmpty() ? "断言未通过" : "发现差异且断言未通过";
        else if (incomplete && !"查询结果为空".equals(verdict) && !base.incomplete() && base.differentKeys().isEmpty()) verdict = "部分验证";
        else if (!incomplete && !assertions.isEmpty() && base.results().size()==1
                && !base.results().getFirst().rows().isEmpty()) verdict = "单库断言通过";
        var report = new Report(base.results(),base.checks(),verdict,incomplete,base.differentKeys(),null);
        var live = report.results().stream().filter(Evidence::usable).toList();
        var findings = report.differentKeys().stream().limit(20).map(k -> explain(k,live,spec)).toList();
        var drill = findings.stream().filter(f -> !f.type().equals("行序不同")).findFirst()
                .map(f -> drill(plan,live,f,run)).orElse(null);
        return new Result(report,repairs,assertions,totals,findings,drill);
    }

    private static Unit unit(AgentPlan plan, EngineType engine) {
        return plan.units().stream().filter(u -> u.engine()==engine).findFirst().orElseThrow();
    }

    private static Assertion skip(Evidence e, Rule r, String reason) {
        return new Assertion(e.engine(),r,"SKIP",reason,List.of());
    }

    static Assertion evaluate(Evidence e, Rule rule, List<String> keys) {
        int count=e.rows().size();
        if (rule.kind()==Kind.ROWS || rule.kind()==Kind.NON_EMPTY) {
            boolean ok=rule.kind()==Kind.ROWS ? rule.value().compareTo(BigDecimal.valueOf(count))==0 : count>0;
            return new Assertion(e.engine(),rule,ok ? "PASS" : "FAIL",count+" 行",List.of());
        }
        if (count==0) return skip(e,rule,"空集，无法验证列值");
        int index=e.columns().indexOf(rule.column());
        if (index<0) return skip(e,rule,"缺少列");
        var violations=new ArrayList<String>();
        for (var row : e.rows()) {
            Object value=row.get(index);
            boolean ok=value!=null;
            if (rule.kind()!=Kind.NON_NULL) {
                if (!(value instanceof Number number) || !Double.isFinite(number.doubleValue())) ok=false;
                else {
                    int cmp=new BigDecimal(value.toString()).compareTo(rule.value());
                    ok=rule.kind()==Kind.MIN ? cmp>=0 : cmp<=0;
                }
            }
            if (!ok) violations.add(ValueEquality.keyOf(keys,e.columns(),row));
        }
        return new Assertion(e.engine(),rule,violations.isEmpty() ? "PASS" : "FAIL",
                count+" 行中 "+violations.size()+" 行不满足",violations.stream().limit(20).toList());
    }

    private static Assertion reconcile(Evidence main, Rule rule, Evidence total) {
        if (!total.usable() || total.rows().size()!=1 || !(total.rows().getFirst().getFirst() instanceof Number n))
            return skip(main,rule,"独立总量查询无有效证据");
        int index=main.columns().indexOf(rule.column());
        BigDecimal sum=BigDecimal.ZERO;
        for (var row : main.rows()) {
            if (!(row.get(index) instanceof Number count)) return skip(main,rule,"分组计数缺失");
            sum=sum.add(new BigDecimal(count.toString()));
        }
        boolean same=sum.compareTo(new BigDecimal(n.toString()))==0;
        return new Assertion(main.engine(),rule,same ? "PASS" : "FAIL","分组合计 "+sum+" / 独立总数 "+n,List.of());
    }

    private static Finding explain(String key, List<Evidence> live, NativeSpec spec) {
        var positions=new EnumMap<EngineType,Integer>(EngineType.class);
        var fields=new LinkedHashSet<String>();
        List<Object> first=null;
        for (var e : live) {
            for (int i=0;i<e.rows().size();i++) {
                var row=e.rows().get(i);
                if (!key.equals(ValueEquality.keyOf(spec.keys(),e.columns(),row))) continue;
                positions.put(e.engine(),i+1);
                if (first==null) first=row;
                else for (int j=0;j<row.size();j++)
                    if (!AgentVerifier.equalNative(first.get(j),row.get(j))) fields.add(e.columns().get(j));
                break;
            }
        }
        String type=positions.size()!=live.size() ? "部分库缺行" : fields.isEmpty() ? "行序不同" : "列值不同";
        return new Finding(key,type,positions,List.copyOf(fields));
    }

    private static Drill drill(AgentPlan plan, List<Evidence> live, Finding finding, Function<Unit,Evidence> run) {
        UUID id=UUID.randomUUID();
        var extra=new ArrayList<Extra>();
        var spec=plan.nativeSpec();
        String metric="";
        try {
            var sample=live.stream().filter(e -> finding.positions().containsKey(e.engine())).findFirst().orElseThrow();
            var row=sample.rows().get(finding.positions().get(sample.engine())-1);
            var anchor=live.stream().anyMatch(e -> e.engine()==EngineType.POSTGRES) ? EngineType.POSTGRES : sample.engine();
            var shape=NativeShape.parse(unit(plan,anchor),spec).shape();
            metric=sample.columns().stream().filter(c -> finding.fields().isEmpty() || finding.fields().contains(c))
                    .filter(c -> shape.detailKey(c,spec)!=null).findFirst().orElseThrow();
            var queries=new ArrayList<Unit>();
            for (var evidence : live) {
                var detail=NativeShape.parse(unit(plan,evidence.engine()),spec).shape()
                        .detail(shape.detailKey(metric,spec),metric,spec,sample.columns(),row);
                if (detail==null) throw new IllegalArgumentException();
                queries.add(detail);
            }
            var ids=new TreeMap<String,List<EngineType>>();
            var values=new HashMap<String,Object>();
            var changed=new HashSet<String>();
            for (var query : queries) {
                var evidence=run.apply(query);
                extra.add(new Extra(query,evidence));
                if (!evidence.usable()) return new Drill(id,finding.key(),metric,"明细缺测或截断，无法确认差集。",extra,Map.of());
                for (var r : evidence.rows()) {
                    if (r.getFirst()==null) continue;
                    var key=ValueEquality.cell(r.getFirst());
                    var engines=ids.computeIfAbsent(key,k -> new ArrayList<>());
                    if (engines.contains(query.engine()))
                        return new Drill(id,finding.key(),metric,"明细键重复，请核查关联是否放大了行数。",extra,Map.of());
                    engines.add(query.engine());
                    if (r.size()==2) {
                        var prior=values.putIfAbsent(key,r.get(1));
                        if (prior!=null && !AgentVerifier.equalNative(prior,r.get(1))) changed.add(key);
                    }
                }
            }
            ids.entrySet().removeIf(e -> e.getValue().size()==live.size() && !changed.contains(e.getKey()));
            var subset=new LinkedHashMap<String,List<EngineType>>();
            ids.entrySet().stream().limit(20).forEach(entry -> subset.put(entry.getKey(),entry.getValue()));
            return new Drill(id,finding.key(),metric,"当前明细有 "+ids.size()+" 个差异 ID，其中 "+changed.size()+" 个指标值不同。最多列出 20 个。",extra,subset);
        } catch (RuntimeException ex) {
            return new Drill(id,finding.key(),metric,"不能安全派生有唯一键的明细，保留原始差异。",extra,Map.of());
        }
    }
}

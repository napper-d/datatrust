package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentPlan.*;
import static com.example.datatrust.agent.AgentVerifier.Evidence;

import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.spi.*;
import com.example.datatrust.suite.ResultAlignment;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jms.annotation.JmsListener;
import org.springframework.stereotype.Service;

@Service
class AgentWorker {
    static final String QUEUE = "quality.agent.run";
    private static final Logger log = LoggerFactory.getLogger(AgentWorker.class);
    private final AgentRepository store;
    private final AgentVerifier verifier;
    private final ExecutorProperties limits;
    private final NativeReview reviewer;
    private final NativeCatalog nativeCatalog;
    private final MovieCatalog catalog;
    private final AgentCompiler compiler;
    private final Map<EngineType,QueryExecutor> executors = new EnumMap<>(EngineType.class);
    private final Map<EngineType,SchemaIntrospector> schemas = new EnumMap<>(EngineType.class);

    AgentWorker(AgentRepository store, AgentVerifier verifier, ExecutorProperties limits,
                List<QueryExecutor> engines, List<SchemaIntrospector> catalogs,
                MovieCatalog catalog, AgentCompiler compiler, NativeCatalog nativeCatalog, NativeReview reviewer) {
        this.reviewer = reviewer;
        this.nativeCatalog = nativeCatalog;
        this.catalog = catalog;
        this.compiler = compiler;
        this.store = store;
        this.verifier = verifier;
        this.limits = limits;
        engines.forEach(x -> executors.put(x.engineType(),x));
        catalogs.forEach(x -> schemas.put(x.engineType(),x));
    }

    @JmsListener(destination = QUEUE)
    public void process(String message) {
        UUID id = UUID.fromString(message);
        if (!store.claim(id)) return;
        var results = new ArrayList<Evidence>();
        try {
            var plan = store.plan(store.run(id).planId()).plan();
            if (plan.nativeSpec()!=null && plan.units().stream().anyMatch(unit -> unit.step()!=Step.MAIN))
                throw AgentCompiler.invalid("原生计划不支持附加查询。");
            var repairs = new ArrayList<NativeChecks.Repair>();
            var effective = new ArrayList<Unit>();
            var codes = new EnumMap<EngineType,String>(EngineType.class);
            var errors = new EnumMap<EngineType,String>(EngineType.class);
            for (Unit unit : plan.units()) {
                if (!store.active(id)) return;
                if (unit.step() == Step.MAIN) {
                    try {
                        if (plan.nativeSpec() != null) {
                            var spec = plan.nativeSpec();
                            var schema = nativeCatalog.inspect(unit.engine());
                            var checked = new NativeGuard(unit.engine(),schema,unit.body())
                                    .check(unit.columns(),spec.keys(),spec.ordered());
                            if (!checked.dependencies().equals(unit.dependencies()) || !unit.params().isEmpty()
                                    || unit.dependencies().stream().anyMatch(name -> !schema.fields().get(name)
                                    .equals(spec.schemas().get(unit.engine()).fields().get(name))))
                                errors.put(unit.engine(),"结构已变化，请重新规划。");
                        } else {
                            var names = schemas.get(unit.engine()).introspect().stream().map(TableSchema::name).toList();
                            var missing = unit.dependencies().stream().filter(name -> !names.contains(name)).toList();
                            if (!missing.isEmpty()) errors.put(unit.engine(),"缺少结构 " + missing);
                        }
                    } catch (com.example.datatrust.web.ApiException ex) {
                        errors.put(unit.engine(),ex.getMessage());
                    } catch (RuntimeException ex) {
                        log.warn("Schema probe {} {}",id,unit.engine(),ex);
                        errors.put(unit.engine(),"结构探查失败，请检查连接及元数据权限。");
                    }
                }
                if (!store.active(id)) return;
                Evidence row = errors.containsKey(unit.engine()) ? failed(unit,errors.get(unit.engine())) : execute(id,unit,plan.nativeSpec()!=null,codes);
                var actual = unit;
                if (plan.input()==null && plan.nativeSpec()!=null && plan.nativeSpec().audit()!=null && codes.containsKey(unit.engine())
                        && repairs.isEmpty() && store.active(id) && store.adaptive(id)) {
                    String code=codes.get(unit.engine());
                    var original=row;
                    if (!store.record(id,"RUNNING",Map.of("results",results,"phase",unit.engine()+" 正在复核方言修复"))) return;
                    try {
                        var correction=reviewer.repair(plan,unit,code);
                        if (!store.active(id)) return;
                        actual=correction.unit();
                        row=execute(id,actual,true);
                        repairs.add(new NativeChecks.Repair(unit.engine(),code,original,correction,
                                row.usable() ? "修复后执行成功" : "重试仍未获得完整结果"));
                    } catch (Exception ex) {
                        if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
                        repairs.add(new NativeChecks.Repair(unit.engine(),code,original,null,"未取得可用的等价修复，保留失败证据"));
                    }
                }
                effective.add(actual);
                if (plan.nativeSpec()!=null && row.usable()) {
                    var keys = plan.nativeSpec().keys();
                    var unique = row.rows().stream().map(r ->
                            com.example.datatrust.compare.ValueEquality.keyOf(keys,unit.columns(),r)).distinct().count();
                    if (unique!=row.rows().size()) row = new Evidence(row.engine(),row.step(),row.columns(),row.rows(),
                            row.elapsedMs(),row.source(),false,"输出比较键不唯一，请补充分组键。");
                }
                results.add(row);
                if (!store.record(id,"RUNNING",Map.of("results",results,"repairs",repairs))) return;
            }
            var report = verifier.verify(plan,results);
            if (plan.nativeSpec()!=null && plan.nativeSpec().audit()!=null) {
                var current = new AgentPlan(null,plan.planner(),plan.description(),effective,plan.usage(),plan.nativeSpec());
                if (!store.record(id,"RUNNING",Map.of("results",results,"repairs",repairs,"phase","正在核对断言与差异"))) return;
                var completed = NativeChecks.finish(current,report,repairs,u -> {
                    if (!store.active(id)) return failed(u,"已取消");
                    return execute(id,u,true);
                });
                store.record(id,"DONE",completed);
                return;
            }
            if (plan.nativeSpec()==null && !report.incomplete() && plan.intent().domain() == Domain.WORK
                    && plan.intent().grouping() == Grouping.YEAR && !report.differentKeys().isEmpty()) {
                store.record(id,"RUNNING",report);
                try {
                    report = report.withDiagnosis(diagnose(id,plan.intent(),Integer.parseInt(report.differentKeys().getFirst())));
                } catch (RuntimeException ex) {
                    log.warn("Optional diagnosis failed {}",id,ex);
                }
            }
            store.record(id,"DONE",report);
        } catch (RuntimeException ex) {
            log.error("Agent run {} failed",id,ex);
            store.stop(id,"FAILED");
        }
    }

    // One bounded follow-up. Preserve the original evidence even if a detail query fails.
    private AgentVerifier.Diagnosis diagnose(UUID id, Intent q, int year) {
        var detail = new Intent(Domain.WORK,Grouping.DETAIL,year,year,q.genre(),q.movieOnly(),
                q.keyword(),q.metrics(),q.engines());
        var plan = compiler.compile(detail,"DIAGNOSTIC",catalog.load());
        var rows = new ArrayList<Evidence>();
        for (var unit : plan.units()) {
            if (!store.active(id)) return null;
            rows.add(execute(id,unit,false));
        }
        var differences = verifier.verify(plan,rows).differentKeys();
        return new AgentVerifier.Diagnosis(year,plan,rows,differences.stream().limit(20).toList());
    }

    private Evidence execute(UUID id, Unit unit, boolean nativeMode) {
        return execute(id,unit,nativeMode,null);
    }

    private Evidence execute(UUID id, Unit unit, boolean nativeMode, Map<EngineType,String> codes) {
        try {
            var language = unit.engine() == EngineType.NEO4J ? QueryLanguage.CYPHER : QueryLanguage.SQL;
            var req = new QueryRequest("AGENT-" + id + "-" + unit.step(),unit.engine(),language,
                    unit.body(),unit.params(), Math.min(limits.defaultTimeoutMs(),nativeMode ? 30000 : 60000),
                    Math.min(limits.maxRows(),nativeMode ? 500 : 10000));
            var result = executors.get(unit.engine()).execute(req);
            var rows = ResultAlignment.align(unit.columns(),result);
            if (unit.step() == Step.TOTAL && rows.size() != 1) return failed(unit,"总量查询没有返回唯一结果。");
            return new Evidence(unit.engine(),unit.step(),unit.columns(),rows,result.elapsedMs(),
                    result.evidenceSource(),result.truncated(),null);
        } catch (RuntimeException ex) {
            var category = NativeReview.category(ex);
            if (codes!=null && category!=null) codes.put(unit.engine(),category);
            log.warn("Query failed {} {} {} {}",id,unit.engine(),unit.step(),category==null ? ex.getClass().getSimpleName() : category);
            return failed(unit, "执行失败，请检查现场模式、字段和数据库连接。运行编号 " + id);
        }
    }

    private static Evidence failed(Unit u,String why) {
        return new Evidence(u.engine(),u.step(),u.columns(),List.of(),0,null,false,why);
    }
}

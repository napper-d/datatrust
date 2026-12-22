package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentCompiler.invalid;
import static java.util.stream.Collectors.*;

import com.example.datatrust.gate.*;
import com.example.datatrust.issue.IssueService;
import com.example.datatrust.lineage.LineageService;
import com.example.datatrust.suite.*;
import com.example.datatrust.web.dto.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;

/** Platform reads and preflight only. A model invocation cannot submit a run. */
@Service
final class PlatformAssistant {
    enum View { CATALOG, CONTRACT, PREPARE, HISTORY, RESULTS, DIFF, RULES, GATE, ISSUES, COVERAGE, REPORT, SIMULATE }
    record Task(View view, String suite, String caseId, String variant, ObjectNode params, Long runId,
                String build, String commit) {}
    record Table(String title,List<String> columns,List<List<String>> rows) {
        Table(String title,String... columns) { this(title,List.of(columns),new ArrayList<>()); }
        void add(Object... cells) {
            rows.add(Arrays.stream(cells).map(c -> c==null || c.toString().isBlank() ? "—" : c.toString()).toList());
        }
    }
    record Panel(View view,String text,Long runId,UUID confirmation,boolean pending,List<Table> tables) {}
    record Finding(IssueView issue, IssueEventView latest) {}
    record Report(Instant exportedAt, RunSummary run, String dataset, ObjectNode contract,
                  List<RunResultView> results, List<CaseDiff> differences,
                  List<AssertionResultView> assertions, List<Finding> findings, GateView gate) {}

    private final SuiteImportService suites;
    private final TestRunRepository records;
    private final RunService runs;
    private final IssueService issues;
    private final GateService gates;
    private final GateEvaluator evaluator;
    private final LineageService lineage;
    private final PlatformLaunch launch;

    PlatformAssistant(SuiteImportService suites,TestRunRepository records,RunService runs,IssueService issues,
                      GateService gates,GateEvaluator evaluator,LineageService lineage,PlatformLaunch launch) {
        this.suites=suites;
        this.records=records;
        this.runs=runs;
        this.issues=issues;
        this.gates=gates;
        this.evaluator=evaluator;
        this.lineage=lineage;
        this.launch=launch;
    }

    private static String clean(String value) { return value==null ? "" : value.strip(); }
    private static String optional(String value) { return clean(value).isEmpty() ? null : value.strip(); }
    private static Panel panel(View view,String text,Table... tables) {
        return new Panel(view,text,null,null,false,List.of(tables));
    }

    private static final java.util.regex.Pattern CASE_ID=java.util.regex.Pattern.compile(
            "(?i)(?<![a-z0-9_])[a-z][0-9]{2,3}(?![a-z0-9_])");

    private static Set<String> references(String prompt) {
        return CASE_ID.matcher(prompt).results().map(m -> m.group().toUpperCase(Locale.ROOT)).collect(toSet());
    }

    List<Object> hints(String prompt) {
        var ids=references(prompt);
        if (ids.isEmpty() || ids.size()>4) return List.of();
        return suites.list().stream().limit(4).flatMap(s -> launch.hints(s.id(),ids).stream()).toList();
    }

    Panel answer(Task task, Long selected, String prompt, AgentProgress progress) {
        View view=Objects.requireNonNullElse(task.view(),View.CATALOG);
        var ids=references(prompt);
        String code=ids.size()==1 ? ids.iterator().next() :
                clean(task.caseId()).toUpperCase(Locale.ROOT).replaceFirst("^CONTRACT:","");
        if (ids.size()>1 && (view==View.PREPARE || view==View.CONTRACT))
            return panel(view,"一次支持单个用例或整套任务，请选择执行范围。");
        String suite=clean(task.suite());
        long requested=task.runId()==null ? 0 : task.runId();
        if (requested< -1 || selected!=null && selected<=0) throw invalid("请指定有效的运行编号。");
        if (view==View.SIMULATE) return simulation();
        progress.step("读取 DataTrust 平台记录");
        boolean runView=switch(view) {
            case RESULTS,DIFF,RULES,GATE,REPORT,ISSUES -> true;
            default -> false;
        };
        if (runView && (requested>0 || requested==0 && selected!=null)) {
            long id=requested>0 ? requested : selected;
            var summary=runs.summary(id);
            if (!suite.isEmpty() && !suite.equalsIgnoreCase(summary.suiteName())) throw invalid("运行不属于指定套件。");
            return run(id,view,code);
        }
        if (view==View.ISSUES && requested==0 && suite.isEmpty()) {
            var table=findings(findings(null,code));
            return panel(view,"问题台账共 "+table.rows().size()+" 条相关记录。",table);
        }
        var available=suites.list().stream().filter(s -> suite.isEmpty() || suite.equalsIgnoreCase(s.name())).toList();
        if (available.isEmpty()) return panel(view,"未找到已导入的套件。请先在契约包页检查导入状态。");
        if (suite.isEmpty() && available.size()>1) {
            var table=new Table("已导入套件","套件","版本","用例","实现");
            available.forEach(s -> table.add(s.name(),s.version(),s.cases(),s.implementations()));
            return panel(view,"请指定套件。",table);
        }
        var s=available.getFirst();
        if (runView) {
            var latest=records.findFirstBySuiteIdAndFocusedCaseIsNullOrderByIdDesc(s.id());
            if (latest.isEmpty()) return panel(view,s.name()+" 暂无整套验收记录。临时查询和单例复测不能证明整套通过。");
            return run(latest.get().getId(),view,code);
        }
        if (view==View.HISTORY) {
            var table=new Table("最近运行","编号","范围","版本","状态","进度","Gate","创建时间");
            for (var r : records.findTop20BySuiteIdOrderByIdDesc(s.id())) {
                var item=runs.summary(r.getId());
                table.add(item.id(),item.focusedCase()==null ? "整套" : item.focusedCase(),item.contractVersion(),
                        item.status(),item.completedCases()+"/"+item.totalCases(),item.gate(),item.createdAt());
            }
            return panel(view,s.name()+" 最近 "+table.rows().size()+" 次运行。",table);
        }
        if (view==View.COVERAGE) return coverage(s,code);
        progress.step("核对登记实现、参数和 Golden");
        if (code.isEmpty() && view!=View.PREPARE) return catalog(s);
        if (view==View.PREPARE && code.isEmpty() && !prompt.matches("(?is).*(套件|整套|全量|正式验收|全部|完整|全套|suite).*"))
            return panel(view,"请指定用例编号或明确要求整套验收。");
        if (view==View.PREPARE && prompt.matches("(?is).*(?:只|仅)(?:在|跑|执行|使用|测|复测)?\\s*(?:postgres|hive|neo4j|spark).*"))
            return panel(view,"平台复测会执行该用例登记的全部引擎，暂不支持只选部分引擎。");
        var params=task.params()==null ? launch.object("{}") : task.params().deepCopy();
        String variant=clean(task.variant());
        if (params.has("variant")) {
            String nested=params.remove("variant").asText();
            if (!variant.isEmpty() && !variant.equals(nested)) return panel(view,"变体不一致，请指定单个变体。");
            variant=nested;
        }
        var target=new PlatformLaunch.Target(s.id(),code,variant,params,optional(task.build()),optional(task.commit()));
        PlatformLaunch.Scope scope;
        try {
            scope=launch.inspect(target);
        } catch (com.example.datatrust.web.ApiException e) {
            return panel(View.CONTRACT,e.getMessage());
        }
        var plan=new Table("预检明细","用例","引擎","参数","Golden","基准行数");
        for (var p : scope.plans())
            plan.add(p.caseId(),p.engine(),p.request().parameters(),p.golden().goldenVersion(),p.golden().actualRowCount());
        boolean full=scope.selected()==null;
        String title=s.name()+" · "+s.version()+" · "+(full ? "整套验收" : code+" 复测");
        String text=title+"，"+scope.plans().size()+" 项实现均有匹配的 Golden。";
        if (target.build()!=null || target.commit()!=null)
            text+=" 构建 "+Objects.toString(target.build(),"—")+"，提交 "+Objects.toString(target.commit(),"—")+"。";
        if (view!=View.PREPARE || prompt.matches("(?s).*(只读|只查|仅查|只看|不(?:要|用|可|能)?(?:执行|运行|启动|提交|创建(?:运行|任务))|仅预览).*"))
            return panel(View.CONTRACT,text+" 未创建运行。",plan);
        text+=full ? " 确认后执行 "+scope.rules().size()+" 条质量规则、同步问题台账并评估 Gate。"
                   : " 确认后只复测此用例，不更新问题台账和 Gate。";
        return new Panel(view,text,null,launch.prepare(scope),false,List.of(plan));
    }

    private Panel catalog(SuiteSummary s) {
        var cases=suites.cases(s.id());
        var table=new Table("用例","编号","名称","引擎","默认参数","Golden");
        for (var c : cases) table.add(c.queryId(),c.title(),String.join(", ",c.engines()),c.params(),c.golden());
        var counts=cases.stream().flatMap(c -> c.engines().stream()).collect(groupingBy(e -> e,TreeMap::new,counting()));
        var impl=counts.entrySet().stream().map(e -> e.getKey()+" "+e.getValue()).collect(joining("、"));
        var suite=suites.require(s.id());
        var rules=launch.rules(suite);
        var rulesTable=new Table("质量规则","编号","类型","对象","级别");
        rules.forEach(r -> rulesTable.add(r.id(),r.type(),r.target(),r.severity()));
        return panel(View.CATALOG,s.name()+" · "+s.version()+" · "+s.dataset()+"，共 "+s.cases()+" 个用例，"
                +s.implementations()+" 项实现（"+impl+"），"+launch.goldenCount(s.id())+" 份登记 Golden，"
                +rules.size()+" 条质量规则。",table,rulesTable);
    }

    private Panel coverage(SuiteSummary s,String code) {
        var matrix=lineage.coverage(s.id());
        var cells=new Table("整套验收覆盖","用例","引擎","有实现","最近结果","结果编号");
        matrix.cells().forEach((key,row) -> {
            if (code.isEmpty() || code.equalsIgnoreCase(key)) row.forEach((engine,cell) ->
                cells.add(key,engine,cell.covered() ? "是" : "否",cell.status(),cell.resultId()));
        });
        if (cells.rows().isEmpty()) return panel(View.COVERAGE,"未找到对应的契约覆盖记录。");
        if (code.isEmpty()) return panel(View.COVERAGE,s.name()+" 的实现覆盖和最近整套运行证据如下。",cells);
        var impact=lineage.impact("contract:"+code,6);
        var nodes=new Table("下游影响","类型","标识","名称","证据");
        impact.nodes().forEach(n -> nodes.add(n.kind(),n.key(),n.label(),n.metadata()));
        return panel(View.COVERAGE,code+" 的血缘返回 "+nodes.rows().size()+" 个节点。"
                +(impact.truncated() ? "已到深度上限。" : "")+" 未执行的实现不计作通过。",cells,nodes);
    }

    private List<Finding> findings(Long id,String code) {
        return issues.list(List.of(),optional(code),null).stream()
                .filter(i -> id==null || id.equals(i.firstSeenRun()) || id.equals(i.lastSeenRun())
                        || i.detail()!=null && i.detail().path("runId").asLong(-1)==id)
                .map(i -> {
                    var events=issues.events(i.id());
                    return new Finding(i,events.isEmpty() ? null : events.getLast());
                }).toList();
    }

    private Table findings(List<Finding> list) {
        var table=new Table("关联问题","编号","用例","引擎","级别","状态","标题","最近事件");
        list.forEach(f -> {
            var i=f.issue();
            var e=f.latest();
            table.add(i.id(),i.caseId(),i.engine(),i.severity(),i.status(),i.title(),
                    e==null ? null : e.createdAt()+" "+e.toStatus()+" "+Objects.toString(e.note(),""));
        });
        return table;
    }

    Report report(long id) {
        var r=runs.summary(id);
        var suite=suites.require(r.suiteId());
        var record=records.findById(id).orElseThrow();
        return new Report(Instant.now(),r,launch.object(suite.getDefinition()).path("dataset").asText(null),
                record.getFocusedDefinition()==null ? null : launch.object(record.getFocusedDefinition()),
                runs.results(id),runs.diffs(id),runs.assertions(id),findings(id,""),gates.latest(id).orElse(null));
    }

    Panel run(long id, View view, String code) {
        var r=runs.summary(id);
        boolean full=r.focusedCase()==null;
        boolean pending=Set.of("PENDING","RUNNING").contains(r.status());
        String title="运行 #"+id+" · "+r.suiteName()+" · "+(full ? "整套验收" : r.focusedCase()+" 复测");
        String gate=full ? Objects.toString(r.gate(),"暂无结论") : "不适用";
        var tables=new ArrayList<Table>();
        String text=title+"，"+r.status()+"，进度 "+r.completedCases()+"/"+r.totalCases()+"。";
        if (view==View.RESULTS || view==View.REPORT || view==View.DIFF) {
            var results=runs.results(id).stream().filter(a -> code.isEmpty() || code.equalsIgnoreCase(a.caseId())).toList();
            var rows=new Table("执行证据","用例","引擎","状态","来源","行数","Golden","错误");
            results.forEach(a -> rows.add(a.caseId(),a.engine(),a.status(),a.evidenceSource(),
                    a.truncated() ? "已截断" : a.rowCount(),a.goldenVersion(),a.errorMessage()));
            var counts=results.stream().collect(groupingBy(a -> a.engine()+" "+a.evidenceSource(),TreeMap::new,counting()));
            text+=" "+(code.isEmpty() ? "" : code+" ")+results.size()+" 项结果，"
                    +results.stream().filter(a -> "PASS".equals(a.status())).count()+" 项通过。Gate "+gate+"。";
            if (!counts.isEmpty()) text+=" "+counts.entrySet().stream()
                    .map(e -> e.getKey()+" "+e.getValue()).collect(joining("，"))+"。";
            tables.add(rows);
        }
        if (view==View.DIFF || view==View.REPORT) {
            var diffs=new Table("Golden 差异样本","用例","版本","类别","行键与各库值");
            for (var d : runs.diffs(id)) if (code.isEmpty() || code.equalsIgnoreCase(d.caseId()))
                d.diff().path("rows").forEach(row -> diffs.add(d.caseId(),d.diff().path("goldenVersion").asText(),row.path("status").asText(),row));
            text+=" 可展示的行差异样本 "+diffs.rows().size()+" 条。";
            tables.add(diffs);
        }
        if (view==View.RULES || view==View.REPORT) {
            var rules=new Table("质量规则","规则","类型","状态","实测","阈值","级别");
            var counts=new Table("规则统计","类型","通过","失败","跳过","其他");
            var assertions=runs.assertions(id);
            assertions.forEach(a -> rules.add(a.ruleId(),a.ruleType(),a.status(),a.actualValue().path("value").asText("—"),
                    a.evidence().path("threshold").asText("—"),a.severity()));
            assertions.stream().collect(groupingBy(AssertionResultView::ruleType,TreeMap::new,
                    groupingBy(AssertionResultView::status,counting()))).forEach((type,row) -> {
                long pass=row.getOrDefault("PASS",0L),fail=row.getOrDefault("FAIL",0L),skip=row.getOrDefault("SKIPPED",0L);
                counts.add(type,pass,fail,skip,row.values().stream().mapToLong(Long::longValue).sum()-pass-fail-skip);
            });
            text+=full ? " 已记录 "+assertions.size()+" 条质量规则结果。" : " 单例复测不执行整套质量规则。";
            tables.add(counts);
            tables.add(rules);
        }
        if (view==View.GATE || view==View.REPORT) {
            var decision=gates.latest(id);
            if (view==View.GATE) text+=" Gate "+gate+"。";
            if (decision.isPresent() && !decision.get().reasons().isEmpty())
                text+=" "+decision.get().reasons().getFirst().message();
            decision.ifPresent(g -> {
                var reasons=new Table("Gate · "+g.decision()+" · "+g.score()+" 分","级别","原因","说明");
                g.reasons().forEach(reason -> reasons.add(reason.severity(),reason.code(),reason.message()));
                tables.add(reasons);
            });
        }
        if (view==View.ISSUES || view==View.DIFF || view==View.REPORT) {
            var table=findings(findings(id,code));
            text+=" 关联问题 "+table.rows().size()+" 条。";
            tables.add(table);
        }
        if (view==View.REPORT || view==View.DIFF) {
            var meta=new Table("运行信息","数据集","契约版本","构建","提交","启动","结束");
            meta.add(launch.object(suites.require(r.suiteId()).getDefinition()).path("dataset").asText(null),r.contractVersion(),r.sutBuild(),r.sutCommit(),r.startedAt(),r.finishedAt());
            tables.add(meta);
        }
        return new Panel(view,text,id,null,pending || full && "SUCCESS".equals(r.status()) && r.gate()==null,tables);
    }

    private Panel simulation() {
        var table=new Table("Gate 推演","假设","判定","依据");
        for (String scenario : List.of("LIVE","RECORDED","SYNTHETIC","缺少实现结果","CRITICAL 断言失败")) {
            var input=new GateInput(0,"simulation",1,scenario.startsWith("缺") ? List.of() :
                    List.of(new GateInput.CaseResult(0L,"example","engine","PASS","HIGH",
                            scenario.startsWith("CRITICAL") ? "LIVE" : scenario)),
                    scenario.startsWith("CRITICAL") ? List.of(new GateInput.AssertionView("rule","type","target","CRITICAL","FAIL"))
                            : List.of(),Set.of());
            var result=evaluator.evaluate(input);
            table.add(scenario,result.decision(),result.reasons().stream().map(GateReason::message).collect(joining("；")));
        }
        return panel(View.SIMULATE,"按当前 Gate 规则推演，假设其余检查通过且无豁免。未提交运行。",table);
    }
}

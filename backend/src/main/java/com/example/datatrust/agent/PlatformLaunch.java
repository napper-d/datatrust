package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentCompiler.invalid;

import com.example.datatrust.assertion.Rule;
import com.example.datatrust.assertion.RulePackLoader;
import com.example.datatrust.suite.*;
import com.example.datatrust.web.dto.CreateRunRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;

/** Resolve existing pack material only. Model values never become query text or file paths. */
@Service
final class PlatformLaunch {
    record Target(long suiteId, String caseId, String variant, ObjectNode params, String build, String commit) {}
    record Scope(Target target, CreateRunRequest request, QueryCase selected, List<CasePlan> plans, List<Rule> rules) {}
    private record Ticket(Scope scope, Instant expires) {}
    private final Map<UUID,Ticket> tickets = new LinkedHashMap<>();
    private final SuiteImportService suites;
    private final QueryCaseRepository cases;
    private final CasePlanner planner;
    private final RulePackLoader loader;
    private final RunService runs;
    private final ObjectMapper json;

    PlatformLaunch(SuiteImportService suites, QueryCaseRepository cases, CasePlanner planner,
                   RulePackLoader loader, RunService runs, ObjectMapper json) {
        this.suites=suites;
        this.cases=cases;
        this.planner=planner;
        this.loader=loader;
        this.runs=runs;
        this.json=json;
    }

    ObjectNode object(String raw) {
        try { return json.readValue(raw, ObjectNode.class); }
        catch (java.io.IOException ex) { throw invalid("契约定义无法解析。"); }
    }

    List<Object> hints(long suiteId, Set<String> ids) {
        var hints=new ArrayList<>();
        var suite=suites.require(suiteId);
        for (var item : cases.findBySuiteIdOrderByQueryIdAsc(suiteId)) {
            if (!ids.contains(item.getQueryId())) continue;
            var def=object(item.getDefinition());
            var variants=new TreeMap<String,Object>();
            for (var v : def.path("goldenVariants").properties()) {
                var copy=def.deepCopy().put("golden",v.getValue().asText());
                try {
                    variants.put(v.getKey(),planner.golden(suite,TestRun.snapshot(item,copy.toString())).params());
                } catch (CasePlanningException e) {
                    variants.put(v.getKey(),"unavailable");
                }
            }
            hints.add(Map.of("caseId",item.getQueryId(),"defaults",def.path("params"),"variants",variants));
        }
        return hints;
    }

    long goldenCount(long suiteId) {
        var paths=new HashSet<String>();
        for (var item : cases.findBySuiteIdOrderByQueryIdAsc(suiteId)) {
            var def=object(item.getDefinition());
            paths.add(def.path("golden").asText());
            def.path("goldenVariants").forEach(n -> paths.add(n.asText()));
        }
        return paths.size();
    }

    List<Rule> rules(TestSuite suite) {
        String source=object(suite.getDefinition()).path("source").asText("");
        return loader.load(source.startsWith("packs/") ? source.substring(6) : suite.getName());
    }

    private static boolean equivalent(JsonNode a, JsonNode b) {
        if (a.isNumber() && b.isNumber()) return a.decimalValue().compareTo(b.decimalValue())==0;
        return a.equals(b);
    }

    private boolean matches(ObjectNode expected, ObjectNode actual) {
        // Some Golden files record omitted optional filters explicitly as null.
        var keys=new HashSet<String>();
        expected.fieldNames().forEachRemaining(keys::add);
        actual.fieldNames().forEachRemaining(keys::add);
        for (String key : keys) {
            if (!equivalent(expected.get(key)==null ? json.nullNode() : expected.get(key),
                            actual.get(key)==null ? json.nullNode() : actual.get(key))) return false;
        }
        return true;
    }

    private QueryCase resolve(TestSuite suite, QueryCase original, Target target) {
        ObjectNode def=object(original.getDefinition());
        ObjectNode defaults=def.withObject("/params");
        ObjectNode requested=defaults.deepCopy();
        requested.setAll(target.params());
        var paths=new LinkedHashMap<String,String>();
        paths.put("", def.path("golden").asText());
        if (!target.caseId().isEmpty())
            def.path("goldenVariants").properties().forEach(e -> paths.put(e.getKey(),e.getValue().asText()));
        for (var entry : paths.entrySet()) {
            if (!target.variant().isEmpty() && !target.variant().equals(entry.getKey())) continue;
            var copy=def.deepCopy().put("golden",entry.getValue());
            var candidate=TestRun.snapshot(original,copy.toString());
            GoldenCase golden=planner.golden(suite,candidate);
            ObjectNode actual=json.valueToTree(golden.params());
            if (!original.getQueryId().equals(golden.caseId()) || golden.goldenVersion()==null
                    || golden.rowCount()!=null && golden.rowCount()!=golden.actualRowCount()) continue;
            if (target.params().properties().stream().anyMatch(e -> !actual.has(e.getKey()))) continue;
            if (!target.variant().isEmpty()) {
                requested=actual.deepCopy();
                requested.setAll(target.params());
            }
            if (!matches(requested,actual)) continue;
            if (entry.getKey().isEmpty()) {
                if (!matches(defaults,actual)) continue;
                return original;
            }
            copy.set("params",actual);
            candidate.setDefinition(copy.toString());
            return candidate;
        }
        throw invalid(original.getQueryId()+" 没有匹配 "+target.variant()+" "+requested+" 的已登记 Golden，已停止，未创建运行。");
    }

    Scope inspect(Target t) {
        if (t.caseId().isEmpty() && (!t.params().isEmpty() || !t.variant().isEmpty()))
            throw invalid("指定参数时请提供单个用例编号。");
        TestSuite suite=suites.require(t.suiteId());
        List<CasePlan> plans=new ArrayList<>();
        QueryCase selected=null;
        try {
            for (var c : cases.findBySuiteIdOrderByQueryIdAsc(t.suiteId())) {
                if (!t.caseId().isEmpty() && !c.getQueryId().equalsIgnoreCase(t.caseId())) continue;
                var q=resolve(suite,c,t);
                if (!t.caseId().isEmpty()) selected=q;
                var engines=planner.implementations(q);
                if (engines.isEmpty()) throw invalid(q.getQueryId()+" 未登记实现。");
                for (String engine : engines) plans.add(planner.plan(suite,q,engine));
            }
        } catch (CasePlanningException e) {
            throw invalid("契约预检失败，已停止。"+e.getMessage());
        }
        if (plans.isEmpty()) throw invalid("没有找到可运行的用例 "+t.caseId()+"。");
        var request=new CreateRunRequest(t.suiteId(),"MANUAL",suite.getVersion(),t.build(),t.commit());
        return new Scope(t,request,selected,List.copyOf(plans),selected==null ? rules(suite) : List.of());
    }

    synchronized UUID prepare(Scope scope) {
        Instant now=Instant.now();
        tickets.values().removeIf(t -> !now.isBefore(t.expires()));
        if (tickets.size()>=64) tickets.remove(tickets.keySet().iterator().next());
        UUID id=UUID.randomUUID();
        tickets.put(id,new Ticket(scope,now.plusSeconds(600)));
        return id;
    }

    long confirm(UUID id) {
        Ticket ticket;
        synchronized (this) { ticket=tickets.remove(id); }
        if (ticket==null || !Instant.now().isBefore(ticket.expires()))
            throw invalid("确认已使用或过期，请重新预检。");
        Scope old=ticket.scope(), now=inspect(old.target());
        if (!now.request().equals(old.request()) || !now.plans().equals(old.plans()) || !now.rules().equals(old.rules()))
            throw invalid("契约、实现、规则或 Golden 已变化，请重新预检。");
        long runId=runs.create(now.request(),now.selected()).getId();
        runs.submit(runId);
        return runId;
    }
}

package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentCompiler.invalid;
import com.example.datatrust.executor.spi.EngineType;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Only explicitly approved, complete live examples can enter retrieval. */
@Service
final class AgentKnowledge {
    record Hint(UUID id, UUID planId, String note) {}
    record Entry(UUID id, UUID runId, UUID planId, String prompt, String note, Instant createdAt) {}
    record Example(Hint reference, List<AgentPlan.Unit> queries) {}
    private final JdbcTemplate db;
    private final AgentRepository store;

    AgentKnowledge(JdbcTemplate db, AgentRepository store) {
        this.db = db;
        this.store = store;
    }

    List<Entry> entries() {
        return db.query("""
                SELECT k.id,k.run_id,r.plan_id,p.prompt,k.note,k.created_at
                FROM agent_knowledge k JOIN agent_run r ON r.id=k.run_id JOIN agent_plan p ON p.id=r.plan_id
                WHERE k.revoked_at IS NULL ORDER BY k.created_at DESC
                """,(rs,i) -> new Entry(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),
                rs.getObject(3,UUID.class),rs.getString(4),rs.getString(5),rs.getTimestamp(6).toInstant()));
    }

    void confirm(UUID runId, String note) {
        if (note==null || note.isBlank() || note.length()>300) throw invalid("请输入 1 至 300 字的已核实口径。");
        var run = store.run(runId);
        var report = run.report();
        var plan = store.plan(run.planId()).plan();
        if (plan.input()!=null) throw invalid("引用了查询结果的语句不能作为模型参考示例。");
        if (!"DONE".equals(run.status()) || plan.nativeSpec()==null || plan.nativeSpec().audit()==null
                || report.path("incomplete").asBoolean(true) || !"各库观测结果一致".equals(report.path("verdict").asText())
                || report.path("results").size()!=plan.units().size() || report.path("repairs").size()>0)
            throw invalid("仅允许确认已复核、完整一致、未临时修复的跨库运行。");
        db.update("""
                INSERT INTO agent_knowledge(id,run_id,note) VALUES (?,?,?)
                ON CONFLICT(run_id) DO UPDATE SET note=excluded.note,created_at=now(),revoked_at=NULL
                """,UUID.randomUUID(),runId,note.strip());
    }

    void revoke(UUID id) {
        if (db.update("UPDATE agent_knowledge SET revoked_at=now() WHERE id=? AND revoked_at IS NULL",id)==0)
            throw invalid("此条知识已撤回或不存在。");
    }

    private static final Pattern WORD = Pattern.compile("[a-z_]{3,}|(?=(\\p{IsHan}{2}))");
    private static Set<String> terms(String text) {
        var terms = new HashSet<String>();
        var words = WORD.matcher(text.toLowerCase(Locale.ROOT));
        while (words.find()) terms.add(words.group(1)==null ? words.group() : words.group(1));
        terms.removeAll(Set.of("核对","三库","数据","统计","输出","数量","查询","按年","各库","分别","只看","全部","降序","升序","作品"));
        return terms;
    }

    List<Example> retrieve(String text, Map<EngineType,NativeCatalog.Schema> current) {
        var wanted = terms(text);
        var candidates = new TreeMap<Integer,List<Entry>>(Comparator.reverseOrder());
        for (var entry : entries()) {
            var common = terms(entry.note()+" "+entry.prompt());
            common.retainAll(wanted);
            if (!common.isEmpty()) candidates.computeIfAbsent(common.size(),n -> new ArrayList<>()).add(entry);
        }
        var examples = new ArrayList<Example>();
        for (var entry : candidates.values().stream().flatMap(List::stream).limit(10).toList()) {
            var plan = store.plan(entry.planId()).plan();
            if (plan.input()!=null) continue;
            var spec = plan.nativeSpec();
            if (!spec.schemas().entrySet().containsAll(current.entrySet())) continue;
            var units = plan.units().stream().filter(u -> current.containsKey(u.engine())).toList();
            if (units.size()!=current.size()) continue;
            try {
                for (var u : units) new NativeGuard(u.engine(),current.get(u.engine()),u.body())
                        .check(u.columns(),spec.keys(),spec.ordered());
            } catch (RuntimeException ignored) { continue; }
            examples.add(new Example(new Hint(entry.id(),entry.planId(),entry.note()),units));
            if (examples.size()==2) break;
        }
        return List.copyOf(examples);
    }
}

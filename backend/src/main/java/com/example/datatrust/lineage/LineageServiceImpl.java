package com.example.datatrust.lineage;

import static com.example.datatrust.lineage.LineageEdgeKind.BLOCKS;
import static com.example.datatrust.lineage.LineageEdgeKind.COVERS;
import static com.example.datatrust.lineage.LineageEdgeKind.EXECUTES;
import static com.example.datatrust.lineage.LineageEdgeKind.PRODUCES;
import static com.example.datatrust.lineage.LineageEdgeKind.RAISES;
import static com.example.datatrust.lineage.LineageNodeKind.CONTRACT;
import static com.example.datatrust.lineage.LineageNodeKind.DIFF;
import static com.example.datatrust.lineage.LineageNodeKind.FINDING;
import static com.example.datatrust.lineage.LineageNodeKind.GATE;
import static com.example.datatrust.lineage.LineageNodeKind.IMPL;
import static com.example.datatrust.lineage.LineageNodeKind.RUN;
import static com.example.datatrust.lineage.LineageNodeKind.TABLE;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Derive a consistent read model from the imported suite and actual evidence. */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class LineageServiceImpl implements LineageService {
    private static final Pattern EVIDENCE = Pattern.compile("(finding|diff|run:[0-9]+):([0-9]+)");
    private final JdbcClient jdbc;

    public LineageServiceImpl(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public CoverageMatrix coverage(long suiteId) {
        List<String> engines = engines(suiteId);
        Map<String, Map<String, CoverageCell>> cells = new LinkedHashMap<>();
        for (var unit : units(suiteId)) {
            var row = cells.computeIfAbsent(unit.contract(), ignored -> {
                Map<String, CoverageCell> empty = new LinkedHashMap<>();
                engines.forEach(engine -> empty.put(engine, new CoverageCell(false, "MISSING", null)));
                return empty;
            });
            if (unit.engine() != null) {
                row.put(unit.engine(), new CoverageCell(true, unit.status(), unit.resultId()));
            }
        }
        return new CoverageMatrix(List.copyOf(cells.keySet()), engines, cells);
    }

    /** 引擎列来自当前套件的 implementations，按首次声明顺序去重。 */
    private List<String> engines(long suiteId) {
        return jdbc.sql("""
                select impl->>'engine' as engine
                from query_case c
                cross join lateral jsonb_array_elements(c.definition->'implementations')
                    with ordinality as x(impl, ord)
                where c.suite_id = ? and impl->>'engine' is not null
                order by c.query_id, ord
                """).param(suiteId).query(String.class).list().stream()
                .collect(java.util.stream.Collectors.toCollection(java.util.LinkedHashSet::new))
                .stream().toList();
    }

    /** 每条契约在 suite.yaml 里声明的逻辑输入表。 */
    private Map<String, List<String>> tables(long suiteId) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        jdbc.sql("""
                select c.query_id, t.table_name
                from query_case c
                cross join lateral jsonb_array_elements_text(
                    coalesce(c.definition->'tables', '[]'::jsonb)) with ordinality as t(table_name, ord)
                where c.suite_id = ?
                order by c.query_id, t.ord
                """).param(suiteId).query(rs -> {
                    result.computeIfAbsent(rs.getString("query_id"), ignored -> new java.util.ArrayList<>())
                            .add(rs.getString("table_name"));
                });
        return result;
    }

    @Override
    public ImpactResult impact(String nodeKey, int maxDepth) {
        // A later PASS must not erase the evidence for an explicitly requested failure.
        var key = EVIDENCE.matcher(nodeKey);
        if (key.matches()) {
            long id;
            try {
                id = Long.parseLong(key.group(2));
            } catch (NumberFormatException ex) {
                return new ImpactResult(nodeKey, List.of(), List.of(), false);
            }
            var resultIds = "finding".equals(key.group(1))
                    ? jdbc.sql("select result_id from issue where id = ? and result_id is not null")
                            .param(id).query(Long.class).list()
                    : List.of(id);
            var graph = new LineageGraph();
            if (!resultIds.isEmpty()) addEvidence(graph, resultIds);
            return graph.impact(nodeKey, maxDepth);
        }
        // The frozen impact port has no suiteId. Never merge contracts from different suites.
        return jdbc.sql("select id from test_suite order by created_at desc, id desc limit 1")
                .query(Long.class).optional()
                .map(id -> graph(id).impact(nodeKey, maxDepth))
                .orElseGet(() -> new ImpactResult(nodeKey, List.of(), List.of(), false));
    }

    @Override
    public String toMermaid(long suiteId) {
        return graph(suiteId).mermaid();
    }

    private record Unit(String contract, String title, String engine, String file, Long resultId, String status) {}

    // Only read ids and statuses, never the potentially large actual and diff JSON.
    private List<Unit> units(long suiteId) {
        return jdbc.sql("""
                select c.query_id, c.title, impl->>'engine', impl->>'file',
                       r.id, coalesce(r.status, 'PENDING')
                from query_case c
                left join lateral jsonb_array_elements(c.definition->'implementations') impl on true
                left join engine_profile e on e.name = impl->>'engine'
                left join lateral (
                    select t.id, t.status
                    from test_result t join test_run run on run.id = t.run_id
                    where t.query_case_id = c.id and t.engine_profile_id = e.id and run.suite_id = c.suite_id
                    order by run.created_at desc, run.id desc, t.id desc limit 1
                ) r on true
                where c.suite_id = ? order by c.query_id, impl->>'engine'
                """).param(suiteId).query((rs, i) -> new Unit(rs.getString(1), rs.getString(2),
                        rs.getString(3), rs.getString(4), rs.getObject(5, Long.class), rs.getString(6))).list();
    }

    private LineageGraph graph(long suiteId) {
        var graph = new LineageGraph();
        var tablesByContract = tables(suiteId);
        var units = units(suiteId);
        for (Unit unit : units) {
            String id = unit.contract();
            String contract = graph.node(CONTRACT, id, id, Map.of("title", unit.title() == null ? id : unit.title()));
            for (String table : tablesByContract.getOrDefault(id, List.of())) {
                graph.link(graph.node(TABLE, table, table, Map.of()), COVERS, contract);
            }
            if (unit.engine() == null) continue;
            String name = id + ":" + unit.engine();
            String impl = graph.node(IMPL, name, name, Map.of("file", unit.file(), "status", unit.status()));
            graph.link(contract, COVERS, impl);
        }
        var results = units.stream().map(Unit::resultId).filter(java.util.Objects::nonNull).toList();
        if (!results.isEmpty()) addEvidence(graph, results);
        // Hand-entered findings have no result id. Require a run to disambiguate the suite.
        jdbc.sql("""
                select i.id, i.case_id, i.engine, i.run_id, i.title, i.status
                from issue i join test_run r on i.run_id = r.id
                where r.suite_id = ? and i.result_id is null and i.dedup_key is null
                  and i.case_id is not null order by i.id
                """).param(suiteId).query(rs -> {
                    String id = rs.getString("case_id");
                    String engine = rs.getString("engine");
                    String source = engine == null ? "contract:" + id : "impl:" + id + ":" + engine;
                    if (!graph.contains(source)) return;
                    String finding = graph.node(FINDING, rs.getString("id"), rs.getString("title"),
                            Map.of("status", rs.getString("status"), "runId", rs.getLong("run_id"), "source", "manual"));
                    graph.link(source, RAISES, finding);
                });
        return graph;
    }

    private void addEvidence(LineageGraph graph, List<Long> results) {
        jdbc.sql("""
                select t.id as result_id, t.run_id, t.status, c.query_id, e.name as engine,
                       i.id as finding_id, i.title, i.status as finding_status, g.id as gate_id, g.decision,
                       exists (select 1 from jsonb_array_elements(g.reasons) reason
                               where reason->>'severity' = 'BLOCKER'
                                 and reason->'details'->>'resultId' = t.id::text) as blocks
                from test_result t
                join query_case c on c.id = t.query_case_id
                join engine_profile e on e.id = t.engine_profile_id
                left join issue i on i.result_id = t.id
                left join lateral (select * from gate_result where run_id = t.run_id
                                   order by created_at desc, id desc limit 1) g on true
                where t.id in (:ids) order by t.id, i.id
                """).param("ids", results).query(rs -> {
                    long result = rs.getLong("result_id");
                    long run = rs.getLong("run_id");
                    String name = rs.getString("query_id") + ":" + rs.getString("engine");
                    String status = rs.getString("status");
                    // A run shared across implementations would link unrelated failures.
                    String execution = graph.node(RUN, run + ":" + result, "#" + run + " " + name + " " + status,
                            Map.of("runId", run, "resultId", result, "status", status));
                    if (graph.contains("impl:" + name)) graph.link("impl:" + name, EXECUTES, execution);
                    String source = execution;
                    if ("FAIL".equals(status) || "ERROR".equals(status)) {
                        source = graph.node(DIFF, Long.toString(result), name + " " + status,
                                Map.of("resultId", result, "runId", run, "status", status));
                        graph.link(execution, PRODUCES, source);
                    }
                    String finding = null;
                    if (rs.getObject("finding_id") != null) {
                        finding = graph.node(FINDING, rs.getString("finding_id"), rs.getString("title"),
                                Map.of("status", rs.getString("finding_status"), "resultId", result,
                                        "runId", run, "source", source));
                        graph.link(source, RAISES, finding);
                    }
                    if (rs.getObject("gate_id") == null) return;
                    String decision = rs.getString("decision");
                    String gate = graph.node(GATE, rs.getString("gate_id"), "#" + run + " " + decision,
                            Map.of("runId", run, "decision", decision));
                    graph.link(execution, PRODUCES, gate);
                    if ("BLOCK".equals(decision) && rs.getBoolean("blocks")) {
                        graph.link(finding == null ? source : finding, BLOCKS, gate);
                    }
                });
    }
}

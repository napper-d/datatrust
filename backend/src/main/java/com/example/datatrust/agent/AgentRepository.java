package com.example.datatrust.agent;

import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class AgentRepository {
    record Revision(UUID id, UUID parentId, String prompt, AgentPlan plan, String savedName, Instant createdAt) {}
    record History(UUID id, String prompt, String savedName, Instant createdAt, UUID runId, String status) {}
    record Run(UUID id, UUID planId, String status, JsonNode report, Instant createdAt) {}

    private final JdbcTemplate db;
    private final ObjectMapper json;
    AgentRepository(JdbcTemplate db, ObjectMapper json) { this.db = db; this.json = json; }

    // Plan and validate all parts before opening this short transaction.
    @org.springframework.transaction.annotation.Transactional
    public List<Revision> createAll(List<String> questions, UUID parent, List<AgentPlan> plans) {
        if (questions.size()!=plans.size()) throw new IllegalArgumentException("Missing query plan");
        var revisions = new java.util.ArrayList<Revision>();
        for (int i=0; i<questions.size(); i++) revisions.add(create(questions.get(i),parent,plans.get(i)));
        return List.copyOf(revisions);
    }

    Revision create(String prompt, UUID parent, AgentPlan plan) {
        UUID id = UUID.randomUUID();
        db.update("insert into agent_plan(id,parent_id,prompt,snapshot) values (?,?,?,?::jsonb)",
                id, parent, prompt, encode(plan));
        return plan(id);
    }

    Revision plan(UUID id) {
        return db.query("select * from agent_plan where id=?", (rs,i) ->
                new Revision(id, rs.getObject("parent_id",UUID.class), rs.getString("prompt"),
                        decode(rs.getString("snapshot"),AgentPlan.class),rs.getString("saved_name"),
                        rs.getTimestamp("created_at").toInstant()), id)
                .stream().findFirst().orElseThrow(() -> missing("计划"));
    }

    List<History> history() {
        return db.query("""
                select p.id,p.prompt,p.saved_name,p.created_at,r.id run_id,r.status
                from agent_plan p left join lateral (
                  select id,status from agent_run where plan_id=p.id order by created_at desc limit 1
                ) r on true order by p.saved_name is not null desc,p.created_at desc limit 100
                """, (rs,i) -> new History(rs.getObject("id",UUID.class),rs.getString("prompt"),
                        rs.getString("saved_name"), rs.getTimestamp("created_at").toInstant(),
                        rs.getObject("run_id",UUID.class),rs.getString("status")));
    }

    Revision save(UUID id, String name) {
        if (name == null || name.isBlank() || name.length() > 100) throw AgentCompiler.invalid("请输入 1 至 100 字的测试名。");
        db.update("update agent_plan set saved_name=? where id=?", name.strip(), id);
        return plan(id);
    }

    boolean adaptive(UUID id) {
        return Boolean.TRUE.equals(db.queryForObject("select adaptive from agent_run where id=?",Boolean.class,id));
    }

    List<UUID> runs(UUID planId) {
        return db.query("select id from agent_run where plan_id=? order by created_at desc limit 50",
                (rs,i) -> rs.getObject(1,UUID.class),planId);
    }

    boolean queue(UUID id, UUID planId, Boolean adaptive) {
        var revision=plan(planId);
        boolean repair=adaptive!=null ? adaptive : revision.savedName()==null;
        return db.update("insert into agent_run(id,plan_id,status,adaptive) values (?,?,'QUEUED',?) on conflict(id) do nothing",
                id,planId,repair) == 1;
    }

    Run run(UUID id) {
        return db.query("select * from agent_run where id=?", (rs,i) ->
                new Run(id,rs.getObject("plan_id",UUID.class),rs.getString("status"),
                        decode(rs.getString("report"),JsonNode.class),rs.getTimestamp("created_at").toInstant()),id)
                .stream().findFirst().orElseThrow(() -> missing("运行"));
    }

    boolean claim(UUID id) {
        return db.update("update agent_run set status='RUNNING',updated_at=now() where id=? and status='QUEUED'",id)==1;
    }

    boolean active(UUID id) {
        return Boolean.TRUE.equals(db.queryForObject("select status='RUNNING' from agent_run where id=?",Boolean.class,id));
    }

    boolean record(UUID id, String status, Object report) {
        return db.update("update agent_run set status=?,report=?::jsonb,updated_at=now() where id=? and status='RUNNING'",
                status, encode(report),id)==1;
    }

    void stop(UUID id, String status) {
        db.update("update agent_run set status=?,updated_at=now() where id=? and status in ('QUEUED','RUNNING')",
                status,id);
    }

    private ApiException missing(String name) { return new ApiException(ErrorCode.NOT_FOUND, name + "不存在"); }
    private String encode(Object value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
    private <T> T decode(String value, Class<T> type) {
        try { return json.readValue(value,type); }
        catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
}

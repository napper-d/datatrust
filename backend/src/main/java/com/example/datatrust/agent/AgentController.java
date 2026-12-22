package com.example.datatrust.agent;

import com.example.datatrust.web.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/agent")
public class AgentController {
    record Message(String prompt, UUID parentId, String mode) {}
    record Confirmation(String note) {}
    private final ObjectMapper events;
    private final AgentKnowledge knowledge;
    private final AgentDialogue dialogue;
    record Save(String name) {}
    private final NativePlanner nativePlanner;
    private final IntentPlanner planner;
    private final ModelGateway model;
    private final AgentRepository store;
    private final AgentRuns runs;

    AgentController(ObjectMapper events, AgentDialogue dialogue, AgentKnowledge knowledge, NativePlanner nativePlanner, IntentPlanner planner, ModelGateway model, AgentRepository store, AgentRuns runs) {
        this.events = events;
        this.dialogue = dialogue;
        this.knowledge = knowledge;
        this.nativePlanner = nativePlanner;
        this.planner = planner;
        this.model = model;
        this.store = store;
        this.runs = runs;
    }

    @PostMapping("/messages")
    AgentDialogue.Reply message(@RequestBody AgentDialogue.Message message) {
        return dialogue.answer(message);
    }

    @PostMapping(value="/messages/stream",produces="application/x-ndjson")
    void stream(@RequestBody AgentDialogue.Message message, HttpServletResponse response) throws IOException {
        response.setContentType("application/x-ndjson;charset=UTF-8");
        response.setHeader("Cache-Control","no-store, no-transform");
        response.setHeader("X-Accel-Buffering","no");
        var output = response.getOutputStream();
        AgentProgress progress = (type,data) -> {
            try {
                output.write(events.writeValueAsBytes(Map.of("type",type,"data",data)));
                output.write('\n');
                output.flush();
            } catch (IOException disconnected) {
                throw new UncheckedIOException(disconnected);
            }
        };
        try {
            AgentDialogue.Reply reply;
            try {
                reply = dialogue.answer(message,progress);
            } catch (UncheckedIOException disconnected) {
                throw disconnected;
            } catch (ApiException problem) {
                progress.emit("error",problem.getMessage());
                return;
            } catch (RuntimeException problem) {
                progress.emit("error","请求未完成，请检查服务状态后重试。");
                return;
            }
            progress.emit("reply",reply);
        } catch (UncheckedIOException disconnected) {
            // A closed stream must never trigger a retry or a second response.
        }
    }

    @GetMapping("/knowledge")
    java.util.List<AgentKnowledge.Entry> entries() { return knowledge.entries(); }

    @PostMapping("/runs/{id}/knowledge")
    java.util.List<AgentKnowledge.Entry> confirm(@PathVariable UUID id, @RequestBody Confirmation body) {
        knowledge.confirm(id,body.note());
        return knowledge.entries();
    }

    @DeleteMapping("/knowledge/{id}")
    java.util.List<AgentKnowledge.Entry> revoke(@PathVariable UUID id) {
        knowledge.revoke(id);
        return knowledge.entries();
    }

    @GetMapping("/plans/{id}/runs")
    java.util.List<UUID> runs(@PathVariable UUID id) { return store.runs(id); }

    @GetMapping("/plans")
    Map<String,Object> history() {
        return Map.of("plans",store.history(),"mode",model.enabled() ? "LLM" : "LOCAL","model",model.name());
    }

    @PostMapping("/plans")
    AgentRepository.Revision propose(@RequestBody Message message) {
        var parent = message.parentId() == null ? null : store.plan(message.parentId()).plan();
        boolean nativeMode = message.mode() == null ? parent != null && parent.nativeSpec() != null
                : "NATIVE".equals(message.mode());
        if (message.mode() != null && !nativeMode && !"V1".equals(message.mode()))
            throw AgentCompiler.invalid("未知规划模式。");
        if (parent != null && nativeMode != (parent.nativeSpec() != null))
            throw AgentCompiler.invalid("请新建对话后切换规划模式。");
        var plan = nativeMode ? nativePlanner.plan(message.prompt(),parent) : planner.plan(message.prompt(),parent);
        return store.create(message.prompt(),message.parentId(),plan);
    }

    @GetMapping("/plans/{id}")
    AgentRepository.Revision plan(@PathVariable UUID id) { return store.plan(id); }

    @PostMapping("/plans/{id}/save")
    AgentRepository.Revision save(@PathVariable UUID id, @RequestBody Save request) {
        return store.save(id,request.name());
    }

    @PostMapping("/plans/{planId}/runs")
    AgentRuns.View submit(@PathVariable UUID planId,
            @RequestParam(required=false) Boolean adaptive,
            @RequestHeader(value="Idempotency-Key", required=false) UUID key) {
        UUID id = key == null ? UUID.randomUUID() : key;
        return runs.present(runs.submit(planId,adaptive,id));
    }

    @GetMapping("/runs/{id}")
    AgentRuns.View run(@PathVariable UUID id) { return runs.present(store.run(id)); }

    @PostMapping("/runs/{id}/cancel")
    AgentRuns.View cancel(@PathVariable UUID id) {
        store.stop(id,"CANCELLED");
        return runs.present(store.run(id));
    }
}

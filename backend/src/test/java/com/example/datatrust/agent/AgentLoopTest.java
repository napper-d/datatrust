package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentPlan.*;
import static com.example.datatrust.executor.spi.EngineType.POSTGRES;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.example.datatrust.web.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AgentLoopTest {
    private final ObjectMapper json=new ObjectMapper();
    private final AgentRepository store=mock(AgentRepository.class);
    private final AgentRuns runs=mock(AgentRuns.class);
    private final NativePlanner planner=mock(NativePlanner.class);
    private final NativeReview review=mock(NativeReview.class);
    private final ModelGateway model=mock(ModelGateway.class);
    private final AgentLoop loop=new AgentLoop(model,json,planner,review,store,runs);
    private final NativePlanner.Request targets=new NativePlanner.Request(List.of(POSTGRES),List.of());
    private final AgentDialogue.Message message=new AgentDialogue.Message("先查编号再查数量",null,null,null,true,null,"DEEP");
    private final NativeCatalog.Schema schema=new NativeCatalog.Schema(Map.of("entity",Map.of("entity_id","text")),
            Map.of(),List.of(),List.of(),List.of());
    private final String query="""
            {"action":"QUERY","question":"先查编号"}
            """;

    private AgentPlan plan(String body) {
        var unit=new Unit(POSTGRES,Step.MAIN,body,Map.of(),List.of("v"),List.of("entity"));
        var spec=new NativeSpec(List.of(),false,List.of(),Map.of(POSTGRES,schema),null,List.of(),
                new Display(false,Map.of("v","值"),"{v}"));
        return new AgentPlan(null,"NATIVE","取数",List.of(unit),null,spec);
    }

    private AgentRepository.Run data(List<?> rows) {
        var result=Map.of("columns",List.of("v"),"rows",rows,"step","MAIN","engine","POSTGRES",
                "source","LIVE","truncated",false);
        return new AgentRepository.Run(UUID.randomUUID(),UUID.randomUUID(),"DONE",
                json.valueToTree(Map.of("incomplete",false,"results",List.of(result))),null);
    }

    private JsonNode response(String action) {
        return json.valueToTree(Map.of("choices",List.of(Map.of("finish_reason","stop","message",Map.of("content",action)))));
    }

    private void prepare(AgentRepository.Run first) {
        when(store.create(anyString(),any(),any())).thenAnswer(inv -> new AgentRepository.Revision(
                UUID.randomUUID(),inv.getArgument(1),inv.getArgument(0),inv.getArgument(2),null,null));
        when(planner.planStep(anyString(),anyString(),any())).thenReturn(plan("SELECT e.entity_id AS v FROM public.entity e"),
                plan("SELECT count(*) AS v FROM public.entity e WHERE e.entity_id = 'DTREF'"));
        when(runs.submit(any(),isNull(),any())).thenReturn(first,data(List.of(List.of(7))));
        when(runs.present(any())).thenAnswer(inv -> new AgentRuns.View(inv.getArgument(0),
                new ResultAnswer(plan("unused"),inv.getArgument(0)).view()));
    }

    @Test void observesResultsAndBindsLocallyWithoutSendingCellsOrRunIds() throws Exception {
        var first=data(List.of(List.of("PRIVATE_ID")));
        prepare(first);
        when(model.complete(anyMap())).thenReturn(response(query),response("""
                {"action":"QUERY","question":"按编号查数量","input":{"step":1,"column":"v","row":1}}
                """),response("""
                {"action":"FINISH","answer":"编号 {1.v} 对应 {2.v} 条记录。"}
                """));
        var reply=loop.run(message,Map.of(),targets,false,AgentProgress.NONE);
        assertThat(reply.execute()).isFalse();
        assertThat(reply.text()).isEqualTo("编号 PRIVATE_ID 对应 7 条记录。");
        var bound=reply.evidence().getLast().revision().plan();
        assertThat(bound.units().getFirst().body()).endsWith("= 'PRIVATE_ID'");
        assertThat(bound.input().runId()).isEqualTo(first.id());
        verify(review).preflight(bound.units());
        var captor=ArgumentCaptor.forClass(Map.class);
        verify(model,times(3)).complete(captor.capture());
        assertThat(json.writeValueAsString(captor.getAllValues())).contains("observations").doesNotContain("PRIVATE_ID",first.id().toString());
        verify(planner).planStep(contains("'DTREF'"),anyString(),any());
    }

    @Test void duplicateAndConflictingResultsNeverTriggerAnotherExecution() throws Exception {
        var first=data(List.of(List.of(10)));
        prepare(first);
        when(model.complete(anyMap())).thenReturn(response(query));
        assertThat(loop.run(message,Map.of(),targets,false,AgentProgress.NONE).text()).contains("停止重复","10");
        verify(runs).submit(any(),isNull(),any());
    }

    @Test void disconnectCancelsOutstandingRun() throws Exception {
        prepare(new AgentRepository.Run(UUID.randomUUID(),UUID.randomUUID(),"RUNNING",json.createObjectNode(),null));
        when(model.complete(anyMap())).thenReturn(response(query));
        assertThatThrownBy(() -> loop.run(message,Map.of(),targets,false,(type,value) -> {
            if ("heartbeat".equals(type)) throw new UncheckedIOException(new IOException());
        })).isInstanceOf(UncheckedIOException.class);
        verify(store).stop(any(),eq("CANCELLED"));
        verify(model).complete(anyMap());
    }

    @Test void unsafeAndMissingInputsAreRejected() {
        var facts=new AnalysisFacts();
        facts.add(1,"测试",plan(""),data(List.of(List.of("a' OR '1'='1"))));
        facts.add(2,"空集",plan(""),data(List.of()));
        facts.add(3,"无序",plan(""),data(List.of(List.of(1),List.of(2))));
        for (int id:List.of(1,2,3,4))
            assertThatThrownBy(() -> facts.filter(new AnalysisFacts.Ref(id,"v",1))).isInstanceOf(ApiException.class);
        var incomplete=data(List.of(List.of(123)));
        ((com.fasterxml.jackson.databind.node.ObjectNode)incomplete.report()).put("incomplete",true);
        assertThatThrownBy(() -> facts.add(4,"test",plan(""),incomplete)).isInstanceOf(ApiException.class);
    }

    @Test void calculationAndConditionalDecisionUseOnlyVerifiedNumbers() {
        var facts=new AnalysisFacts();
        var a=new AnalysisFacts.Ref(1,"v",1);
        var b=new AnalysisFacts.Ref(2,"v",1);
        facts.add(1,"数量",plan(""),data(List.of(List.of(68))));
        facts.add(2,"总数",plan(""),data(List.of(List.of(96))));
        facts.calculate(3,"占比","PERCENT",a,b);
        assertThat(facts.finish("{1.v} 占 {2.v} 的 {3.percent}%。")).contains("70.83%");
        assertThat(facts.finish("伪造 900 结果")).doesNotContain("900");
        assertThat(facts.check(4,"是否超过","GT",a,b,null,"")).isFalse();
        assertThat(facts.metadata().getLast()).containsEntry("met",false);
        assertThatThrownBy(() -> facts.check(5,"阈值","GT",a,null,java.math.BigDecimal.ONE,"超过十"))
                .isInstanceOf(ApiException.class);
        facts.add(5,"无记录",plan(""),data(List.of(List.of(0))));
        assertThatThrownBy(() -> facts.calculate(6,"比值","RATIO",b,new AnalysisFacts.Ref(5,"v",1)))
                .isInstanceOf(ApiException.class);
    }
}

package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentDialogue.*;
import static com.example.datatrust.agent.AgentDialogue.Action.*;
import static com.example.datatrust.executor.spi.EngineType.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.example.datatrust.web.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AgentDialogueTest {
    private final ModelGateway model=mock(ModelGateway.class);
    private final AgentRepository store=mock(AgentRepository.class);
    private final NativeCatalog catalog=mock(NativeCatalog.class);
    private final NativePlanner nativePlanner=mock(NativePlanner.class);
    private final IntentPlanner planner=mock(IntentPlanner.class);
    private final ObjectMapper json=new ObjectMapper();
    private final AgentLoop loop=mock(AgentLoop.class);
    private final AgentDialogue service=new AgentDialogue(model,json,store,catalog,nativePlanner,planner,loop,org.mockito.Mockito.mock(PlatformAssistant.class));
    private final UUID parent=UUID.randomUUID(), runId=UUID.randomUUID();
    private final AgentPlan plan=new AgentPlan(null,"NATIVE","每年作品数",List.of(new AgentPlan.Unit(
            POSTGRES,AgentPlan.Step.MAIN,"PRIVATE_QUERY",Map.of(),List.of("yr","n"),List.of("entity"))),null,
            new AgentPlan.NativeSpec(List.of("yr"),true,List.of(),Map.of()));

    @BeforeEach void setup() {
        when(model.enabled()).thenReturn(true);
        when(store.plan(parent)).thenReturn(new AgentRepository.Revision(parent,null,"test",plan,null,null));
    }

    private JsonNode envelope(String finish, Object message) {
        return json.valueToTree(Map.of("choices",List.of(Map.of("message",message,"finish_reason",finish)),
                "model","deepseek-test","usage",Map.of("prompt_tokens",7,"completion_tokens",4)));
    }

    private JsonNode tool(String name,String args) {
        var call=Map.of("id","call1","type","function","function",Map.of("name",name,"arguments",args));
        return envelope("tool_calls",Map.of("tool_calls",List.of(call)));
    }

    private JsonNode text(String content) { return envelope("stop",Map.of("content",content)); }

    @Test void streamedDialogueDoesNotExposePlannerSelection() throws Exception {
        var events=new ArrayList<String>();
        AgentProgress progress=(type,data) -> events.add(type+" "+data);
        when(model.respond(anyMap(),same(progress))).thenAnswer(call -> {
            var sent=json.writeValueAsString(call.getArgument(0,Map.class));
            assertThat(sent).doesNotContain("V1","V2","NATIVE","PRIVATE_QUERY");
            progress.emit("delta","你好");
            return text("你好");
        });
        var reply=service.answer(follow("你是谁"),progress);
        assertThat(reply.action()).isEqualTo(CHAT);
        assertThat(events).containsExactly("step 理解请求","delta 你好");
        verifyNoInteractions(catalog,nativePlanner,planner);
    }

    private Message follow(String text) { return new Message(text,parent,runId,"NATIVE",true,List.of()); }

    @Test void selfIntroductionReturnsPlainTextEvenWithAnActiveTest() throws Exception {
        when(model.complete(anyMap())).thenReturn(text("我是 DataTrust 只读测试助手。"));
        var reply=service.answer(follow("请你介绍一下你自己"));
        assertThat(reply.action()).isEqualTo(CHAT);
        assertThat(reply.execute()).isFalse();
        assertThat(reply.revision()).isNull();
        assertThat(reply.text()).contains("DataTrust");
        assertThat(reply.usage().completionTokens()).isEqualTo(4);
        verify(model).complete(anyMap());
        verify(store,only()).plan(parent);
        verifyNoInteractions(nativePlanner,catalog,planner);
    }

    @Test void schemaExplorationUsesOnlySelectedLiveCatalog() throws Exception {
        var schema=new NativeCatalog.Schema(Map.of("entity",Map.of("year","integer")),Map.of(),List.of(),List.of(),List.of());
        when(catalog.inspect(POSTGRES)).thenReturn(schema);
        when(model.complete(anyMap())).thenReturn(tool("describe_schema","{\"engines\":[\"POSTGRES\"]}"),text("entity 表"));
        var reply=service.answer(new Message("PG 有哪些表",null,null,"NATIVE",true,null));
        assertThat(reply.action()).isEqualTo(SCHEMA);
        assertThat(reply.text()).contains("1 张表","entity");
        assertThat(reply.schemas()).containsOnlyKeys(POSTGRES);
        assertThat(reply.execute()).isFalse();
        verify(catalog,only()).inspect(POSTGRES);
        verifyNoInteractions(store,nativePlanner,planner);
    }

    @Test void meaningAndCalculationsUseLocalEvidenceWithoutSendingRows() throws Exception {
        var report=json.readTree("""
                {"incomplete":false,"results":[{"engine":"POSTGRES","step":"MAIN","columns":["yr","n"],
                  "source":"LIVE","truncated":false,"rows":[["PRIVATE_NAME",7]]}]}
                """);
        when(store.run(runId)).thenReturn(new AgentRepository.Run(runId,parent,"DONE",report,null));
        when(model.complete(anyMap())).thenReturn(tool("explain_test","{\"focus\":\"MEANING\"}"),
                tool("calculate_result","{\"operation\":\"MAX\",\"column\":\"n\"}"));
        var answer=service.answer(follow("解释一下刚才的结果"));
        assertThat(answer.text()).contains("PRIVATE\\_NAME","7","每年作品数").doesNotContain("断言","1 行");
        var calculated=service.answer(follow("最大值是多少？"));
        assertThat(calculated.text()).contains("7");
        var requests=ArgumentCaptor.forClass(Map.class);
        verify(model,times(2)).complete(requests.capture());
        assertThat(json.writeValueAsString(requests.getAllValues())).doesNotContain("PRIVATE_NAME","PRIVATE_QUERY");
        verifyNoInteractions(nativePlanner,planner,catalog);
        verify(store,never()).create(any(),any(),any());
    }

    @Test void explanationUsesOnlyTheSelectedRunsSummary() throws Exception {
        var report=json.readTree("""
                {"verdict":"各库观测结果一致","incomplete":false,
                "results":[{"source":"LIVE","engine":"POSTGRES","step":"MAIN","rows":[["PRIVATE_ROW"]]}],
                "differentKeys":["PRIVATE_KEY"],"checks":[{"matched":true,"label":"主查询","diff":"PRIVATE_DIFF"}],
                "assertions":[{"engine":"POSTGRES","rule":{"kind":"TOTAL"},"status":"PASS",
                   "observed":"分组合计 852 / 独立总数 852","offendingKeys":["PRIVATE_KEY"]}]}
                """);
        when(store.run(runId)).thenReturn(new AgentRepository.Run(runId,parent,"DONE",report,null));
        when(model.complete(anyMap())).thenReturn(tool("explain_test","{}"),text("合计 852。"));
        var reply=service.answer(follow("上次的数字是怎么来的"));
        assertThat(reply.action()).isEqualTo(EXPLAIN);
        assertThat(reply.execute()).isFalse();
        assertThat(reply.usage().promptTokens()).isEqualTo(14);
        var requests=ArgumentCaptor.forClass(Map.class);
        verify(model,times(2)).complete(requests.capture());
        assertThat(json.writeValueAsString(requests.getAllValues())).contains("852","matchedChecks").doesNotContain("PRIVATE_");
        verifyNoInteractions(nativePlanner,catalog,planner);
        verify(store,never()).create(any(),any(),any());
    }

    @Test void explanationRejectsUnrelatedRun() throws Exception {
        when(store.run(runId)).thenReturn(new AgentRepository.Run(runId,UUID.randomUUID(),"DONE",null,null));
        when(model.complete(anyMap())).thenReturn(tool("explain_test","{}"));
        assertThatThrownBy(() -> service.answer(follow("解释结果"))).isInstanceOf(ApiException.class);
        verify(model).complete(anyMap());
    }

    @Test void planUsesToolSelectionAndEnforcesPreviewOnServer() throws Exception {
        var selected=tool("plan_query","{\"engines\":[\"POSTGRES\"],\"profiles\":[],\"previewOnly\":false}");
        when(model.complete(anyMap())).thenReturn(selected);
        when(nativePlanner.plan(anyString(),same(plan),any())).thenReturn(plan);
        var created=new AgentRepository.Revision(UUID.randomUUID(),parent,"test",plan,null,null);
        when(store.create(anyString(),eq(parent),same(plan))).thenReturn(created);
        var preview=service.answer(follow("改成 PG，只给我语句"));
        assertThat(preview.action()).isEqualTo(PLAN);
        assertThat(preview.revision()).isSameAs(created);
        assertThat(preview.execute()).isFalse();
        var captured=ArgumentCaptor.forClass(NativePlanner.Selection.class);
        verify(nativePlanner).plan(anyString(),same(plan),captured.capture());
        assertThat(captured.getValue().targets().engines()).containsExactly(POSTGRES);
        assertThat(service.answer(new Message("只看PG",parent,null,"NATIVE",false,List.of())).execute()).isFalse();
        assertThat(service.answer(follow("改成 PG，不要四舍五入")).execute()).isTrue();
    }

    @Test void invalidOrUnsupportedToolNeverFallsThroughToPlanning() throws Exception {
        when(model.complete(anyMap())).thenReturn(tool("execute_sql","{}"),
                tool("plan_query","{\"engines\":[\"FIXTURE\"]}"),tool("describe_schema","{\"sql\":\"text\"}"),
                envelope("length",Map.of("content","partial")),tool("plan_query","{"));
        for (int i=0;i<5;i++) {
            var reply=service.answer(follow("帮我看看"));
            assertThat(reply.action()).isEqualTo(CLARIFY);
            assertThat(reply.execute()).isFalse();
        }
        verifyNoInteractions(nativePlanner,catalog,planner);
        verify(store,never()).create(any(),any(),any());
    }

    @Test void explicitCommandsStayLocalAndModelCannotTriggerManagement() throws Exception {
        assertThat(service.answer(follow("重新执行")).action()).isEqualTo(RUN);
        assertThat(service.answer(follow("查看查询语句")).action()).isEqualTo(STATEMENTS);
        assertThat(service.answer(follow("保存为 年度测试")).name()).isEqualTo("年度测试");
        verify(model,never()).complete(anyMap());
        when(model.complete(anyMap())).thenReturn(tool("manage_test","{}"));
        var reply=service.answer(follow("怎么重新执行？"));
        assertThat(reply.action()).isEqualTo(MANAGE);
        assertThat(reply.execute()).isFalse();
        verifyNoInteractions(nativePlanner,catalog,planner);
    }

    @Test void offlineHelpDoesNotCallTheModel() throws Exception {
        when(model.enabled()).thenReturn(false);
        var help=service.answer(new Message("你是谁",null,null,"V1",true,List.of()));
        assertThat(help.action()).isEqualTo(CHAT);
        verify(model,never()).complete(anyMap());
        verifyNoInteractions(nativePlanner,catalog,planner,store);
    }

    private JsonNode compound() {
        return tool("plan_query","""
                {"engines":["POSTGRES"],"profiles":[],"previewOnly":false,
                 "questions":["全体平均分","得分最高的作品"]}
                """);
    }

    @Test void splitKeepsOrderAndPreviewWithoutLeakingSiblingOrParent() throws Exception {
        when(model.complete(anyMap())).thenReturn(compound());
        when(nativePlanner.plan(anyString(),isNull(),any())).thenReturn(plan);
        var parts=List.of(store.plan(parent),store.plan(parent));
        when(store.createAll(List.of("全体平均分","得分最高的作品"),parent,List.of(plan,plan))).thenReturn(parts);
        var result=service.answer(follow("只生成语句，查全体平均分和得分最高的作品"));
        assertThat(result.execute()).isFalse();
        assertThat(result.parts()).hasSize(2);
        var captured=ArgumentCaptor.forClass(NativePlanner.Selection.class);
        verify(nativePlanner).plan(eq("全体平均分"),isNull(),captured.capture());
        assertThat(captured.getValue().part()).isTrue();
        assertThat(captured.getValue().envelope().toString()).doesNotContain("得分最高");
        verify(nativePlanner).plan(eq("得分最高的作品"),isNull(),any());
        verify(store,never()).create(any(),any(),any());
    }

    @Test void clarificationInSecondPartDoesNotSaveOrExecuteFirst() throws Exception {
        when(model.complete(anyMap())).thenReturn(compound());
        when(nativePlanner.plan(anyString(),isNull(),any())).thenReturn(plan)
                .thenThrow(new NativePlanner.Clarification("按哪个评分？"));
        var result=service.answer(follow("查全体平均分和得分最高的作品"));
        assertThat(result.action()).isEqualTo(CLARIFY);
        assertThat(result.execute()).isFalse();
        verify(store,never()).createAll(any(),any(),any());
        verify(store,never()).create(any(),any(),any());
    }

    @Test void independentFollowUpDoesNotReusePreviousGrouping() throws Exception {
        when(model.complete(anyMap())).thenReturn(tool("plan_query","""
                {"engines":["POSTGRES"],"profiles":[],"inherit":false,"questions":[],"previewOnly":false}
                """));
        when(nativePlanner.plan(anyString(),isNull(),any())).thenReturn(plan);
        var created=store.plan(parent);
        when(store.create(anyString(),eq(parent),same(plan))).thenReturn(created);
        var result=service.answer(follow("哪部作品时长最长？"));
        verify(nativePlanner).plan(eq("哪部作品时长最长？"),isNull(),any());
        assertThat(result.parts()).isEmpty();
        assertThat(result.execute()).isTrue();
    }

    @Test void plannerCanRecoverAnUnsplitQuestionWithoutEnablingExecution() throws Exception {
        var prompt="查总数和前五名";
        when(model.complete(anyMap())).thenReturn(tool("plan_query","""
                {"engines":["POSTGRES"],"profiles":[],"questions":[],"previewOnly":false}
                """));
        var questions=List.of("查总数","查前五名");
        when(nativePlanner.plan(anyString(),isNull(),any())).thenThrow(new NativePlanner.Split(questions))
                .thenReturn(plan,plan);
        var parts=List.of(store.plan(parent),store.plan(parent));
        when(store.createAll(questions,null,List.of(plan,plan))).thenReturn(parts);
        var result=service.answer(new Message(prompt,null,null,null,false,List.of()));
        assertThat(result.execute()).isFalse();
        assertThat(result.parts()).isEqualTo(parts);
    }

    @Test void duplicateCallsAreRoutedAgainBeforeAnyPlanning() throws Exception {
        var call=compound().at("/choices/0/message/tool_calls/0");
        var duplicates=envelope("tool_calls",Map.of("tool_calls",List.of(call,call)));
        when(model.complete(anyMap())).thenReturn(duplicates,compound());
        when(nativePlanner.plan(anyString(),isNull(),any())).thenReturn(plan);
        var parts=List.of(store.plan(parent),store.plan(parent));
        when(store.createAll(anyList(),eq(parent),anyList())).thenReturn(parts);
        var reply=service.answer(follow("查平均分和得分最高的作品"));
        assertThat(reply.parts()).isEqualTo(parts);
        verify(model,times(2)).complete(anyMap());
        verify(store).createAll(anyList(),eq(parent),anyList());
        verify(nativePlanner,times(2)).plan(anyString(),isNull(),any());
    }

    @Test void multiStepNeedsExplicitClientSupportAndExecutionPermission() throws Exception {
        var route=tool("investigate","""
                {"engines":["POSTGRES"],"profiles":[],"verification":false,"previewOnly":false}
                """);
        when(model.complete(anyMap())).thenReturn(route);
        for (var msg:List.of(follow("先查再计算"),
                new Message("只生成语句，不执行",null,null,null,true,null,"DEEP"),
                new Message("先查再计算",null,null,null,false,null,"AUTO"))) {
            assertThat(service.answer(msg).execute()).isFalse();
        }
        verifyNoInteractions(loop);
        var msg=new Message("先查再计算",null,null,null,true,null,"AUTO");
        service.answer(msg);
        verify(loop).run(eq(msg),anyMap(),eq(new NativePlanner.Request(List.of(POSTGRES),List.of())),eq(false),any());
    }
}

package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentPlan.*;
import static com.example.datatrust.executor.spi.EngineType.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.example.datatrust.compare.ComparisonEngineImpl;
import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.config.PackLocator;
import com.example.datatrust.config.PackProperties;
import com.example.datatrust.executor.spi.*;
import com.example.datatrust.web.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AgentTest {
    private final MovieCatalog catalog = new MovieCatalog(new PackLocator(new PackProperties("../packs")));
    private final AgentCompiler compiler = new AgentCompiler();
    private final ObjectMapper json = new ObjectMapper();
    private final IntentPlanner planner = new IntentPlanner(catalog,compiler,new ModelGateway("","","",json));
    private final AgentVerifier verifier = new AgentVerifier(new ComparisonEngineImpl());

    @Test void composesAndRevisesWithoutCaseTemplates() {
        var plan = planner.plan("按年核对三个库 2000 到 2010 年的剧情片数量",null);
        assertThat(plan.units()).hasSize(6);
        assertThat(plan.units().getFirst().body()).contains("JOIN public.entity_genre",":genre","GROUP BY");
        assertThat(plan.units().get(1).body()).doesNotContain("GROUP BY");
        assertThat(plan.units().get(2).body()).contains("movie_dw.entity","{genre}");
        assertThat(plan.units().get(4).body()).contains("HAS_GENRE","$genre","link.source");
        var next = planner.plan("改成喜剧，年份延到 2015，只在PG查",plan);
        assertThat(next.intent().genre()).isEqualTo("G_COMEDY");
        assertThat(next.intent().start()).isEqualTo(2000);
        assertThat(next.intent().end()).isEqualTo(2015);
        assertThat(next.units()).hasSize(2);
        assertThat(plan.intent().genre()).isEqualTo("G_DRAMA");
        var detail = planner.plan("只看 2008 年作品明细",next);
        assertThat(detail.units()).hasSize(1);
        assertThat(detail.units().getFirst().body()).contains("DISTINCT e.entity_id").doesNotContain("count(");
        assertThat(detail.intent().genre()).isEqualTo("G_COMEDY");
    }

    @Test void reviewsAggregateByCommentDateAndBindTitleAsData() {
        var plan = planner.plan("三库比较 2010 年每月评论数、平均评分和评分总和",null);
        assertThat(plan.units().getFirst().columns()).containsExactly("year","month","review_count","avg_rating","rating_sum");
        assertThat(plan.units().get(2).body()).contains("review_year","month(r.review_date)");
        assertThat(plan.units().get(4).body()).contains("REVIEWED","sum(r.rating)");
        var keyword = planner.plan("PostgreSQL 查片名包含 Harry Potter 的作品总数",null).units().getFirst();
        assertThat(keyword.body()).contains(":keyword").doesNotContain("Harry");
        assertThat(keyword.params()).containsEntry("keyword","harry potter");
    }

    @Test void rejectsUnsupportedOrDestructiveRequests() {
        for (String text : List.of("删除所有电影","导演的电影数","剧情和喜剧的交集","按月统计作品数",
                "2020 到 2010 年作品","查询演员排行","随便查查","评分超过 4 的电影","评论中剧情片数量"))
            assertThatThrownBy(() -> planner.plan(text,null)).as(text).isInstanceOf(ApiException.class);
    }

    @Test void modelCanOnlyEmitLogicalRequests() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var output = new AtomicReference<String>();
        server.createContext("/", request -> {
            request.getRequestBody().readAllBytes();
            byte[] body = json.writeValueAsBytes(Map.of("choices",List.of(Map.of("message",Map.of("content",output.get()))),
                    "model","mock-flash","usage",Map.of("prompt_tokens",310,"completion_tokens",75)));
            request.sendResponseHeaders(200,body.length);
            request.getResponseBody().write(body);
            request.close();
        });
        server.start();
        try {
            var model = new ModelGateway("http://127.0.0.1:" + server.getAddress().getPort(),"test","",json);
            var agent = new IntentPlanner(catalog,compiler,model);
            var original = planner.plan("2011 年的剧情片",null);
            output.set(json.writeValueAsString(Map.of("intent",original.intent())));
            var plan = agent.plan("按这个意思查",null);
            assertThat(plan.units()).isEqualTo(original.units());
            assertThat(plan.usage().model()).isEqualTo("mock-flash");
            assertThat(plan.usage().promptTokens()).isEqualTo(310);
            assertThat(plan.usage().completionTokens()).isEqualTo(75);
            output.set("   ");
            assertThatThrownBy(() -> agent.plan("?",null)).hasMessageContaining("空白");
            output.set("{\"question\":\"你想统计哪一类？\"}");
            assertThatThrownBy(() -> agent.plan("?",null)).hasMessageContaining("哪一类");
            output.set("{\"intent\":{\"sql\":\"SELECT 1\"}}");
            assertThatThrownBy(() -> agent.plan("?",null)).isInstanceOf(ApiException.class);
        } finally { server.stop(0); }
    }

    private static AgentVerifier.Evidence main(EngineType engine,int count,String source,boolean truncated) {
        return new AgentVerifier.Evidence(engine,Step.MAIN,List.of("year","entity_count"),
                List.of(List.of(2008,count)),1,source,truncated,null);
    }

    @Test void keepsDifferencesEvenWhenOtherEvidenceIsUnavailable() {
        var plan = planner.plan("2008 年剧情片",null);
        var report = verifier.verify(plan,List.of(main(POSTGRES,40,"LIVE",false),
                main(HIVE,40,"RECORDED",false),main(NEO4J,38,"LIVE",false)));
        assertThat(report.incomplete()).isTrue();
        assertThat(report.verdict()).isEqualTo("发现差异");
        assertThat(report.differentKeys()).containsExactly("2008");
        assertThat(report.checks()).hasSize(1);
        assertThat(verifier.verify(plan,List.of(main(NEO4J,40,"LIVE",true))).verdict()).isEqualTo("证据不足");
        assertThat(verifier.verify(plan,List.of(main(POSTGRES,40,"LIVE",false))).verdict()).isEqualTo("部分验证");
    }

    @Test void checksTotalsAndDoesNotTreatExecutionAsValidation() {
        var plan = planner.plan("PG 2008 年作品数量",null);
        var total = new AgentVerifier.Evidence(POSTGRES,Step.TOTAL,List.of("entity_count"),
                List.of(List.of(39L)),1,"LIVE",false,null);
        assertThat(verifier.verify(plan,List.of(main(POSTGRES,40,"LIVE",false),total)).verdict()).isEqualTo("发现差异");
        assertThat(verifier.verify(plan,List.of(main(POSTGRES,39,"LIVE",false),total)).verdict()).isEqualTo("分组合计与总数一致");
        var alone = planner.plan("PG 2008 年作品总数",null);
        assertThat(verifier.verify(alone,List.of(new AgentVerifier.Evidence(POSTGRES,Step.MAIN,
                total.columns(),total.rows(),1,"LIVE",false,null))).verdict()).isEqualTo("已执行，未验证");
    }

    @Test void oneBoundedDrilldownIdentifiesMissingId() {
        var store = mock(AgentRepository.class);
        UUID id = UUID.randomUUID();
        var plan = planner.plan("2008 年的作品数量，Postgres 和 Neo4j",null);
        when(store.claim(id)).thenReturn(true);
        when(store.run(id)).thenReturn(new AgentRepository.Run(id,id,"RUNNING",null,null));
        when(store.plan(id)).thenReturn(new AgentRepository.Revision(id,null,"test",plan,null,null));
        when(store.active(id)).thenReturn(true);
        when(store.record(eq(id),anyString(),any())).thenReturn(true);
        var workers = new java.util.ArrayList<QueryExecutor>();
        var probes = new java.util.ArrayList<SchemaIntrospector>();
        for (var engine : plan.intent().engines()) {
            var ex = mock(QueryExecutor.class);
            when(ex.engineType()).thenReturn(engine);
            int n = engine == POSTGRES ? 2 : 1;
            when(ex.execute(any())).thenReturn(
                    new QueryResult(List.of("year","entity_count"),List.of(List.of(2008,n)),10,false),
                    new QueryResult(List.of("entity_count"),List.of(List.of(n)),10,false),
                    new QueryResult(List.of("entity_id"),n==2 ? List.of(List.of("A"),List.of("B")) : List.of(List.of("A")),10,false));
            workers.add(ex);
            var probe = mock(SchemaIntrospector.class);
            when(probe.engineType()).thenReturn(engine);
            when(probe.introspect()).thenReturn(List.of(new TableSchema(engine==POSTGRES?"entity":"node:Entity",List.of(),List.of())));
            probes.add(probe);
        }
        new AgentWorker(store,verifier,new ExecutorProperties(1000,100),workers,probes,catalog,compiler,new NativeCatalog(probes,workers),mock(NativeReview.class)).process(id.toString());
        var captor = ArgumentCaptor.forClass(AgentVerifier.Report.class);
        verify(store).record(eq(id),eq("DONE"),captor.capture());
        var report = captor.getValue();
        assertThat(report.verdict()).isEqualTo("发现差异");
        assertThat(report.diagnosis().differentIds()).containsExactly("B");
        workers.forEach(ex -> verify(ex,times(3)).execute(any()));
    }
}

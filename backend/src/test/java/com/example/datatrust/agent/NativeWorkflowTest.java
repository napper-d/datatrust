package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentPlan.*;
import static com.example.datatrust.agent.AgentVerifier.*;
import static com.example.datatrust.agent.NativeReview.*;
import static com.example.datatrust.executor.spi.EngineType.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.example.datatrust.compare.ComparisonEngineImpl;
import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.spi.*;
import com.example.datatrust.web.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class NativeWorkflowTest {
    private final AgentVerifier verifier=new AgentVerifier(new ComparisonEngineImpl());
    private final List<String> columns=List.of("yr","n");
    private final List<String> keys=List.of("yr");
    private final NativeCatalog.Schema sql=new NativeCatalog.Schema(Map.of("entity",
            Map.of("entity_id","text","year","integer")),Map.of("entity",List.of("entity_id")),List.of(),List.of(),List.of());
    private final NativeCatalog.Schema graph=new NativeCatalog.Schema(Map.of("node:Entity",
            Map.of("entity_id","String","year","Long")),Map.of(),List.of(),List.of(),List.of());
    private final Map<EngineType,NativeCatalog.Schema> schemas=Map.of(POSTGRES,sql,NEO4J,graph);
    private final String query="SELECT e.year AS yr, count(DISTINCT e.entity_id) AS n FROM public.entity e "
            +"WHERE e.year >= 2000 AND e.year <= 2010 GROUP BY e.year ORDER BY yr";
    private final String cypher="MATCH (e:Entity) WHERE e.year >= 2000 AND e.year <= 2010 "
            +"WITH e.year AS year_key, count(DISTINCT e.entity_id) AS cnt RETURN year_key AS yr, cnt AS n ORDER BY yr";
    private final Rule total=new Rule(Kind.TOTAL,"n",null);
    private final Rule rows=new Rule(Kind.ROWS,null,BigDecimal.ONE);

    private AgentPlan plan(List<Rule> rules) {
        var draft=new NativePlanner.Draft("年度作品",columns,keys,true,Map.of(POSTGRES,query,NEO4J,cypher));
        var units=NativePlanner.validate(draft,schemas);
        var spec=new NativeSpec(keys,true,List.of(),schemas,new Audit(Decision.APPROVE,"年","通过",List.of(),rules),List.of());
        return new AgentPlan(null,"NATIVE","年度作品",units,null,spec);
    }

    @Test void ordinaryQueriesReviewMeaningWithoutInventingAcceptanceCriteria() throws Exception {
        var model = mock(ModelGateway.class);
        var json = new ObjectMapper();
        var reviewer = new NativeReview(model,json,mock(NativeCatalog.class));
        var display = new Display(false,Map.of("yr","年份","n","作品数量"),"");
        var spec = new NativeSpec(keys,true,List.of(),schemas,null,List.of(),display);
        var message = Map.of("content",json.writeValueAsString(Map.of("decision","APPROVE",
                "grain","每年一行","reason","按作品年份去重统计","risks",List.of())));
        when(model.complete(anyMap())).thenReturn(json.valueToTree(Map.of("choices",
                List.of(Map.of("finish_reason","stop","message",message)))));
        var result = reviewer.review(Map.of("request","按年份统计作品数"),plan(List.of()).units(),spec);
        assertThat(result.audit().decision()).isEqualTo(Decision.APPROVE);
        assertThat(result.audit().tests()).containsExactly(new Rule(Kind.MIN,"n",BigDecimal.ZERO));
        var calls=ArgumentCaptor.forClass(Map.class);
        verify(model).complete(calls.capture());
        assertThat(json.writeValueAsString(calls.getValue())).contains("作品数量","普通查询").doesNotContain("NON_EMPTY");
    }

    private Evidence main(EngineType engine,int n) {
        return new Evidence(engine,Step.MAIN,columns,List.of(List.of(2008,n)),1,"LIVE",false,null);
    }

    @Test void independentTotalsAndSymmetricDifferenceKeepOriginalEvidence() throws Exception {
        var plan=plan(List.of(total,rows));
        var report=verifier.verify(plan,List.of(main(POSTGRES,2),main(NEO4J,1)));
        var output=NativeChecks.finish(plan,report,List.of(),unit -> {
            assertThat(unit.body()).contains("e.year >= 2000").doesNotContain("ORDER","GROUP BY"," WITH ");
            boolean pg=unit.engine()==POSTGRES;
            List<List<Object>> values;
            if (unit.step()==Step.TOTAL) values=List.of(List.of(pg ? 2 : 1));
            else {
                assertThat(unit.body()).contains("e.year = 2008","DISTINCT e.entity_id AS detail_id");
                values=pg ? List.of(List.of("A"),List.of("B")) : List.of(List.of("A"));
            }
            return new Evidence(unit.engine(),unit.step(),unit.columns(),values,1,"LIVE",false,null);
        });
        assertThat(output.base().verdict()).isEqualTo("发现差异");
        assertThat(output.drill().membership()).containsExactlyEntriesOf(Map.of("B",List.of(POSTGRES)));
        assertThat(output.findings().getFirst().fields()).containsExactly("n");
        assertThat(output.assertions()).hasSize(4).allMatch(a -> "PASS".equals(a.status()));
        var json=new ObjectMapper().valueToTree(output);
        assertThat(json.path("results").size()).isEqualTo(2);
        assertThat(json.path("totals").size()).isEqualTo(2);
    }

    @Test void sameWrongAnswersStillFailIndependentAssertions() {
        var plan=plan(List.of(total,new Rule(Kind.ROWS,null,BigDecimal.TEN)));
        var report=verifier.verify(plan,List.of(main(POSTGRES,2),main(NEO4J,2)));
        var result=NativeChecks.finish(plan,report,List.of(),u ->
                new Evidence(u.engine(),Step.TOTAL,u.columns(),List.of(List.of(3)),10,"LIVE",false,null));
        assertThat(result.base().verdict()).isEqualTo("断言未通过");
        assertThat(result.assertions()).hasSize(4).allMatch(a -> a.status().equals("FAIL"));
        assertThat(result.drill()).isNull();
    }

    @Test void incompleteEvidenceNeverPassesOrInventsMissingIds() {
        var plan=plan(List.of(total));
        var diff=verifier.verify(plan,List.of(main(POSTGRES,2),main(NEO4J,1)));
        var result=NativeChecks.finish(plan,diff,List.of(),u ->
                new Evidence(u.engine(),u.step(),u.columns(),List.of(),1,"LIVE",true,null));
        assertThat(result.base().incomplete()).isTrue();
        assertThat(result.assertions()).allMatch(a -> a.status().equals("SKIP"));
        assertThat(result.drill().membership()).isEmpty();
        assertThat(result.drill().summary()).contains("截断");
    }

    @Test void checksRejectContradictoryMetricsUnknownAliasesAndTopNTotals() {
        var plan=plan(List.of(total));
        List<Unit> changed=plan.units().stream().map(u -> u.engine()!=POSTGRES ? u :
                new Unit(POSTGRES,Step.MAIN,query.replace("count(","sum("),Map.of(),columns,u.dependencies())).toList();
        assertThatThrownBy(() -> validated(plan.nativeSpec().audit(),changed,plan.nativeSpec())).isInstanceOf(ApiException.class);
        var invalid=plan(List.of(new Rule(Kind.NON_NULL,"secret",null)));
        assertThatThrownBy(() -> validated(invalid.nativeSpec().audit(),invalid.units(),invalid.nativeSpec()))
                .isInstanceOf(ApiException.class);
        var top=plan.units().stream().map(u -> new Unit(u.engine(),Step.MAIN,u.body()+" LIMIT 5",Map.of(),columns,u.dependencies())).toList();
        assertThatThrownBy(() -> validated(plan.nativeSpec().audit(),top,plan.nativeSpec())).isInstanceOf(ApiException.class);
    }

    @Test void scalarDrillDownRequiresLiveIdAndExposesChangedValues() {
        var p=plan(List.of());
        var units=p.units().stream().map(u -> new Unit(u.engine(),u.step(),
                u.body().replace("count(DISTINCT e.entity_id)","avg(e.year)"),u.params(),u.columns(),u.dependencies())).toList();
        var revised=new AgentPlan(null,"NATIVE","均值",units,null,p.nativeSpec());
        var diff=verifier.verify(revised,List.of(main(POSTGRES,2007),main(NEO4J,2008)));
        var result=NativeChecks.finish(revised,diff,List.of(),u -> {
            assertThat(u.body()).contains("e.entity_id AS detail_id","e.year AS detail_value","e.year IS NOT NULL");
            return new Evidence(u.engine(),u.step(),u.columns(),List.of(List.of("B",u.engine()==POSTGRES ? 2007 : 2008)),
                    1,"LIVE",false,null);
        });
        assertThat(result.drill().membership()).containsKey("B");
        assertThat(result.drill().summary()).contains("1 个指标值不同");
    }

    @Test void semanticReviewRejectsOmittedFiltersBeforeSaving() throws Exception {
        var model=mock(ModelGateway.class);
        var catalog=mock(NativeCatalog.class);
        var review=mock(NativeReview.class);
        var mapper=new ObjectMapper();
        var planner=new NativePlanner(model,mapper,catalog,review,mock(AgentKnowledge.class));
        var call=Map.of("id","id1","type","function","function",Map.of("name","inspect_schema",
                "arguments",mapper.writeValueAsString(new NativePlanner.Request(List.of(POSTGRES),List.of()))));
        var first=mapper.valueToTree(Map.of("choices",List.of(Map.of("message",Map.of("tool_calls",List.of(call))))));
        var draft=new NativePlanner.Draft("年度",columns,keys,true,Map.of(POSTGRES,query));
        var msg=Map.of("content",mapper.writeValueAsString(draft));
        var answer=mapper.valueToTree(Map.of("choices",List.of(Map.of("message",msg,"finish_reason","stop"))));
        when(model.complete(anyMap())).thenReturn(first,answer,answer);
        when(catalog.inspect(POSTGRES)).thenReturn(sql);
        var reject=new Audit(Decision.REVISE,"年度","未限定类型",List.of(),List.of());
        when(review.review(anyMap(),anyList(),any())).thenReturn(new Reviewed(reject,1,1));
        assertThatThrownBy(() -> planner.plan("按年统计喜剧电影",null))
                .isInstanceOf(ApiException.class).hasMessageContaining("未限定类型");
        verify(model,times(3)).complete(anyMap());
        verify(review,times(2)).preflight(anyList());
    }

    @Test void missingRequestedTotalIsRestoredOnlyWithPrimaryKeyEvidence() {
        var p=plan(List.of(rows));
        var request="核对分组合计与全段独立去重总数是否相同";
        var a=p.nativeSpec().audit();
        var corrected=ensureRequestedTotal(request,a,p.units(),p.nativeSpec());
        assertThat(corrected.tests()).containsExactly(rows,total);
        assertThat(ensureRequestedTotal("只显示明细",a,p.units(),p.nativeSpec())).isSameAs(a);
        var top=p.units().stream().map(u -> new Unit(u.engine(),u.step(),u.body()+" LIMIT 1",u.params(),
                u.columns(),u.dependencies())).toList();
        assertThatThrownBy(() -> ensureRequestedTotal(request,a,top,p.nativeSpec())).isInstanceOf(NativePlanner.Clarification.class);
        var noPg=p.units().stream().filter(u -> u.engine()!=POSTGRES).toList();
        assertThatThrownBy(() -> ensureRequestedTotal(request,a,noPg,p.nativeSpec())).isInstanceOf(NativePlanner.Clarification.class);
    }

    @Test void rejectsUnclassifiedInfrastructureFailures() {
        assertThat(category(new SQLException("login","28000"))).isNull();
        assertThat(category(new SQLException("timeout","57014"))).isNull();
        assertThat(category(new SQLException("disconnected","08006"))).isNull();
        assertThat(category(new SQLException("path=private","42883"))).isEqualTo("SQLSTATE 42883");
    }

    @Test void failedEngineIsRepairedOnceAndOriginalPlanIsNotOverwritten() throws Exception {
        var p=plan(List.of(rows));
        var store=mock(AgentRepository.class);
        UUID id=UUID.randomUUID();
        when(store.claim(id)).thenReturn(true);
        when(store.run(id)).thenReturn(new AgentRepository.Run(id,id,"RUNNING",null,null));
        when(store.plan(id)).thenReturn(new AgentRepository.Revision(id,null,"test",p,null,null));
        when(store.active(id)).thenReturn(true);
        when(store.adaptive(id)).thenReturn(true);
        when(store.record(eq(id),anyString(),any())).thenReturn(true);
        var nativeCatalog=mock(NativeCatalog.class);
        when(nativeCatalog.inspect(POSTGRES)).thenReturn(sql);
        when(nativeCatalog.inspect(NEO4J)).thenReturn(graph);
        var postgres=mock(QueryExecutor.class);
        var neo=mock(QueryExecutor.class);
        when(postgres.engineType()).thenReturn(POSTGRES);
        when(neo.engineType()).thenReturn(NEO4J);
        var result=new QueryResult(columns,List.of(List.of(2008,2)),1,false);
        when(neo.execute(any())).thenReturn(result);
        when(postgres.execute(any())).thenThrow(new QueryExecutionException("x",POSTGRES,"failure",
                new SQLException("synthetic type error","42883"))).thenReturn(result);
        var review=mock(NativeReview.class);
        var replacement=new Unit(POSTGRES,Step.MAIN,query+" ASC",Map.of(),columns,List.of("entity"));
        when(review.repair(eq(p),any(),eq("SQLSTATE 42883"))).thenReturn(new Correction(replacement,p.nativeSpec().audit(),5,6));
        new AgentWorker(store,verifier,new ExecutorProperties(5000,500),List.of(postgres,neo),List.of(),
                null,null,nativeCatalog,review).process(id.toString());
        verify(postgres,times(2)).execute(any());
        verify(neo,times(1)).execute(any());
        var captured=ArgumentCaptor.forClass(NativeChecks.Result.class);
        verify(store).record(eq(id),eq("DONE"),captured.capture());
        var report=captured.getValue();
        assertThat(report.repairs().getFirst().original().error()).isNotBlank();
        assertThat(report.base().verdict()).isEqualTo("各库观测结果一致");
        assertThat(p.units()).noneMatch(u -> u.body().equals(replacement.body()));
    }

    @Test void correctedQueriesAreGuardedBeforeExecution() throws Exception {
        var model=mock(ModelGateway.class);
        var catalog=mock(NativeCatalog.class);
        var mapper=new ObjectMapper();
        var p=plan(List.of());
        var pg=p.units().stream().filter(u -> u.engine()==POSTGRES).findFirst().orElseThrow();
        var msg=Map.of("content",mapper.writeValueAsString(Map.of("body",query+" LIMIT 1")));
        var reply=Map.of("message",msg,"finish_reason","stop");
        when(model.complete(anyMap())).thenReturn(mapper.valueToTree(Map.of("choices",List.of(reply))));
        var review=new NativeReview(model,mapper,catalog);
        assertThatThrownBy(() -> review.repair(p,pg,"SQLSTATE 42883")).isInstanceOf(ApiException.class);
        verifyNoInteractions(catalog);
    }
}

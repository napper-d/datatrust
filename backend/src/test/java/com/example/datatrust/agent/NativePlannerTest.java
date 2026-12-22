package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentPlan.*;
import static com.example.datatrust.executor.spi.EngineType.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.example.datatrust.compare.ComparisonEngineImpl;
import com.example.datatrust.executor.spi.*;
import com.example.datatrust.web.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class NativePlannerTest {
    private final NativeCatalog.Schema sql = new NativeCatalog.Schema(Map.of(
            "entity",Map.of("entity_id","text","year","integer"),
            "entity_person",Map.of("entity_id","text","role","text","person_id","text")),
            Map.of(), List.of("entity_person.entity_id=entity.entity_id"),List.of(),List.of());
    private final NativeCatalog.Schema graph = new NativeCatalog.Schema(Map.of(
            "node:Person",Map.of("person_id","String"), "node:Entity",Map.of("entity_id","String"),
            "rel:DIRECTED",Map.of("role","String")),Map.of(),List.of(),List.of(),List.of("Person-[DIRECTED]->Entity"));
    private final List<String> columns = List.of("pid","n");
    private final List<String> keys = List.of("pid");
    private final String query = """
            SELECT a.person_id AS pid, count(DISTINCT e.entity_id) AS n
            FROM public.entity_person a JOIN public.entity e ON e.entity_id=a.entity_id
            WHERE a.role='director' AND e.year>=1990 GROUP BY a.person_id
            HAVING count(DISTINCT e.entity_id)>=2 ORDER BY n DESC, pid LIMIT 10
            """;
    private final String cypher = """
            MATCH (p:Person)-[d:DIRECTED]->(e:Entity) WHERE d.role='director'
            WITH p.person_id AS pid, count(DISTINCT e.entity_id) AS n WHERE n>=2
            RETURN pid, n ORDER BY n DESC, pid ASC LIMIT 10
            """;

    @Test void validatesAgainstLiveStructureAndRequiresMatchingTopN() {
        var schemas = Map.of(POSTGRES,sql,HIVE,sql,NEO4J,graph);
        var texts = new EnumMap<>(Map.of(POSTGRES,query,HIVE,query.replace("public.","movie_dw."),NEO4J,cypher));
        var draft = new NativePlanner.Draft("排名",columns,keys,true,texts);
        var units = NativePlanner.validate(draft,schemas);
        assertThat(units).hasSize(3);
        assertThat(units.stream().filter(u -> u.engine()==NEO4J).findFirst().orElseThrow().dependencies())
                .containsExactly("node:Person","rel:DIRECTED","node:Entity");
        texts.put(NEO4J,cypher.replace("10","9"));
        assertThatThrownBy(() -> NativePlanner.validate(draft,schemas)).isInstanceOf(ApiException.class);
        texts.remove(NEO4J);
        assertThatThrownBy(() -> NativePlanner.validate(draft,schemas)).isInstanceOf(ApiException.class);
    }

    @ParameterizedTest
    @ValueSource(strings={"SELECT * FROM public.entity e","SELECT e.unknown AS n FROM public.entity e",
            "SELECT e.year AS n FROM other.entity e","SELECT count(*) AS n FROM public.entity e; SELECT 1",
            "SELECT count(*) AS n FROM public.entity e -- comment","SELECT 1 AS n FROM public.entity e",
            "SELECT custom(e.year) AS n FROM public.entity e","DELETE FROM public.entity",
            "SELECT count(*) AS n FROM public.entity e JOIN public.entity_person p ON e.year=p.person_id",
            "SELECT count(*) AS n FROM public.entity e LIMIT 5", "SELECT count(*) AS n FROM public.entity e WHERE e.year IN (SELECT 1)"})
    void rejectsSqlOutsideGrammar(String body) {
        assertThatThrownBy(() -> new NativeGuard(POSTGRES,sql,body).check(List.of("n"),List.of(),false))
                .isInstanceOf(ApiException.class);
    }

    @ParameterizedTest
    @ValueSource(strings={"MATCH (p:Person) RETURN p AS n","MATCH (p:Person) DELETE p RETURN count(*) AS n",
            "MATCH (p:Person), (e:Entity) RETURN count(*) AS n", "MATCH (p:Person) RETURN p.secret AS n",
            "MATCH (p:Person)<-[:DIRECTED]-(e:Entity) RETURN count(*) AS n",
            "MATCH (p:Person)-[:DIRECTED*]->(e:Entity) RETURN count(*) AS n"})
    void rejectsUnsupportedGraphPatterns(String body) {
        assertThatThrownBy(() -> new NativeGuard(NEO4J,graph,body).check(List.of("n"),List.of(),false))
                .isInstanceOf(ApiException.class);
    }

    @Test void filtersPrivateFieldsAndIgnoresUnapprovedProbes() {
        var schema = mock(SchemaIntrospector.class);
        var executor = mock(QueryExecutor.class);
        when(schema.engineType()).thenReturn(POSTGRES);
        when(executor.engineType()).thenReturn(POSTGRES);
        when(schema.introspect()).thenReturn(List.of(new TableSchema("review",List.of(
                new ColumnSchema("rating","float",true),new ColumnSchema("body","text",true)),List.of())));
        var catalog = new NativeCatalog(List.of(schema),List.of(executor));
        var result = catalog.inspect(POSTGRES);
        assertThat(result.fields().get("review")).containsOnlyKeys("rating");
        assertThat(catalog.profile(result,List.of("review.body","review.rating"))).isEmpty();
        verify(executor,never()).execute(any());
    }

    @Test void acceptsOnlyToolGroundedDraftAndBoundsRegeneration() throws Exception {
        var gateway = mock(ModelGateway.class);
        var catalog = mock(NativeCatalog.class);
        var json = new ObjectMapper();
        var reviewer = mock(NativeReview.class);
        var audit = new NativeReview.Audit(NativeReview.Decision.APPROVE,"人","核对",List.of(),List.of());
        when(reviewer.review(anyMap(),anyList(),any())).thenReturn(new NativeReview.Reviewed(audit,0,0));
        var planner = new NativePlanner(gateway,json,catalog,reviewer,mock(AgentKnowledge.class));
        when(catalog.inspect(POSTGRES)).thenReturn(sql);
        when(catalog.profile(sql,List.of())).thenReturn(Map.of());
        var tool = Map.of("id","call1","type","function","function",Map.of("name","inspect_schema",
                "arguments",json.writeValueAsString(new NativePlanner.Request(List.of(POSTGRES),List.of()))));
        var first = json.valueToTree(Map.of("choices",List.of(Map.of("message",Map.of("tool_calls",List.of(tool))))));
        when(gateway.complete(anyMap())).thenReturn(first,completion(json,"SELECT * FROM public.entity e"),
                completion(json,query));
        var planned = planner.plan("仅 PostgreSQL 排名",null);
        assertThat(planned.units().getFirst().body()).isEqualTo(query);
        assertThat(planned.nativeSpec().tools()).hasSize(4);
        assertThat(planned.usage().completionTokens()).isEqualTo(20);
        verify(gateway,times(3)).complete(anyMap());
        verify(catalog).inspect(POSTGRES);
    }

    private com.fasterxml.jackson.databind.JsonNode completion(ObjectMapper mapper, String sql) throws Exception {
        var draft = new NativePlanner.Draft("排行",columns,keys,true,Map.of(POSTGRES,sql));
        var choice = Map.of("message",Map.of("content",mapper.writeValueAsString(draft)),"finish_reason","stop");
        return mapper.valueToTree(Map.of("choices",List.of(choice),"model","test","usage",Map.of("completion_tokens",10)));
    }

    @Test void orderedResultsFailOnRankChangeAndReplayOldSnapshots() throws Exception {
        var mapper = new ObjectMapper();
        var old = mapper.readValue("{\"planner\":\"LOCAL\",\"units\":[]}",AgentPlan.class);
        assertThat(old.nativeSpec()).isNull();
        var draft = new NativePlanner.Draft("排名",columns,keys,true,Map.of(POSTGRES,query,NEO4J,cypher));
        var schemas = Map.of(POSTGRES,sql,NEO4J,graph);
        var units = NativePlanner.validate(draft,schemas);
        var plan = new AgentPlan(null,"NATIVE","排名",units,null,new NativeSpec(keys,true,List.of(),schemas));
        assertThat(mapper.readValue(mapper.writeValueAsBytes(plan),AgentPlan.class)).isEqualTo(plan);
        var verifier = new AgentVerifier(new ComparisonEngineImpl());
        List<List<Object>> rows = List.of(List.of("a",3),List.of("b",2));
        var a = new AgentVerifier.Evidence(POSTGRES,Step.MAIN,columns,rows,1,"LIVE",false,null);
        var b = new AgentVerifier.Evidence(NEO4J,Step.MAIN,columns,rows.reversed(),1,"LIVE",false,null);
        assertThat(verifier.verify(plan,List.of(a,b)).differentKeys()).containsExactly("a","b");
        assertThat(verifier.verify(plan,List.of(a)).incomplete()).isTrue();
        var large = new AgentVerifier.Evidence(POSTGRES,Step.MAIN,columns,
                List.of(List.of("a",2000000L)),1,"LIVE",false,null);
        var offByOne = new AgentVerifier.Evidence(NEO4J,Step.MAIN,columns,
                List.of(List.of("a",2000001L)),1,"LIVE",false,null);
        assertThat(verifier.verify(plan,List.of(large,offByOne)).verdict()).isEqualTo("发现差异");
    }
}

package com.example.datatrust.draft;

import static com.example.datatrust.draft.ContractDraft.invalid;

import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.config.EnvPlaceholders;
import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.hive.HiveQueryExecutor;
import com.example.datatrust.executor.hive.HiveSchemaIntrospector;
import com.example.datatrust.executor.jdbc.JdbcConnections;
import com.example.datatrust.executor.jdbc.JdbcSchemaIntrospector;
import com.example.datatrust.executor.neo4j.Neo4jConnections;
import com.example.datatrust.executor.neo4j.Neo4jQueryExecutor;
import com.example.datatrust.executor.neo4j.Neo4jSchemaIntrospector;
import com.example.datatrust.executor.spi.QueryRequest;
import com.example.datatrust.executor.spi.SchemaIntrospector;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.datatrust.web.ApiException;
import java.util.*;
import org.springframework.stereotype.Component;

/** movie-dw only. Disclose authorized identifiers, never profiles or data samples. */
@Component
record NativeCatalog(EngineProfileRepository profiles, ObjectMapper json, ExecutorProperties defaults,
                     EnvPlaceholders env, JdbcConnections jdbc, Neo4jConnections graph,
                     HiveQueryExecutor hive, Neo4jQueryExecutor neo4j) {
    record Schema(Map<String,Set<String>> fields, List<String> links, List<String> directions) {
        boolean joins(String left, String right) {
            return links.contains(left+"="+right) || links.contains(right+"="+left);
        }
    }

    private static final Map<String,Set<String>> ACCESS = new TreeMap<>();
    static {
        allow("entity node:Entity","entity_id tconst display_title year year_conflict runtime_minutes imdb_title_type genre_count person_count has_imdb_credit size method confidence representative_asin");
        allow("entity_person rel:ACTED_IN rel:DIRECTED","entity_id person_id role sources confidence link_method ordering character");
        allow("person node:Person","person_id name source name_form imdb_name_match");
        allow("genre_dim node:Genre","genre_id name_en name_zh code parent_id status");
        allow("entity_genre product_genre rel:HAS_GENRE rel:PRODUCT_GENRE","entity_id asin genre_id source");
        allow("entity_product rel:BELONGS_TO","entity_id asin");
        allow("product node:Product","asin title v8_class media_format page_status category_l1 runtime_minutes tconst director_count actor_count genre_count");
        allow("review rel:REVIEWED","review_id asin rating review_date review_year helpful_yes helpful_total duplicate_count");
        ACCESS.put("node:Reviewer",Set.of());
    }
    private static void allow(String objects, String fields) {
        for (var name : objects.split(" ")) ACCESS.put(name,Set.of(fields.split(" ")));
    }
    private static final Map<String,String> TYPES = Map.of("postgres","JDBC","hive","HIVE","neo4j","NEO4J");
    private static final List<String> EDGES = List.of("Person-[ACTED_IN]->Entity","Person-[DIRECTED]->Entity",
            "Entity-[HAS_GENRE]->Genre","Product-[PRODUCT_GENRE]->Genre","Product-[BELONGS_TO]->Entity",
            "Reviewer-[REVIEWED]->Product");

    Schema inspect(String engine) {
        try {
            var profile = profiles.findByName(engine).orElseThrow();
            var config = json.readTree(profile.getConfig());
            String dataset = engine.equals("postgres") ? "movie_dw_sample" : "movie_dw";
            if (!profile.isEnabled() || !TYPES.get(engine).equals(profile.getType())
                    || !config.path("readOnly").asBoolean() || !dataset.equals(config.path("dataset").asText())
                    || !"live".equals(config.path("demoMode").asText("live")))
                throw invalid(engine+" 需要启用 movie-dw 只读 LIVE 配置。");
            SchemaIntrospector inspector = switch (engine) {
                case "postgres" -> new JdbcSchemaIntrospector(jdbc, engine);
                case "hive" -> new HiveSchemaIntrospector(profiles, json, defaults, env, engine);
                case "neo4j" -> new Neo4jSchemaIntrospector(graph, defaults, engine);
                default -> throw invalid("不支持该引擎。");
            };
            var fields = new TreeMap<String,Set<String>>();
            for (var table : inspector.introspect()) {
                var permitted = ACCESS.get(table.name());
                if (permitted == null) continue;
                var columns = new TreeSet<String>();
                for (var c : table.columns()) if (permitted.contains(c.name())) columns.add(c.name());
                fields.put(table.name(), columns);
            }
            if (fields.isEmpty()) throw invalid(engine+" 未发现授权结构。");
            var links = new ArrayList<String>();
            for (var dim : List.of("entity.entity_id","genre_dim.genre_id","person.person_id","product.asin")) {
                var pair = dim.split("\\.");
                if (!fields.getOrDefault(pair[0],Set.of()).contains(pair[1])) continue;
                fields.forEach((name, cols) -> {
                    if (!name.equals(pair[0]) && cols.contains(pair[1])) links.add(name+"."+pair[1]+"="+dim);
                });
            }
            var directions = EDGES.stream().filter(edge -> {
                var parts = edge.split("-\\[|]->");
                return fields.containsKey("node:"+parts[0]) && fields.containsKey("rel:"+parts[1])
                        && fields.containsKey("node:"+parts[2]);
            }).toList();
            return new Schema(fields, links, directions);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw invalid(engine+" 结构读取失败，请检查连接与数据装载状态。");
        }
    }

    void explain(String engine, String body) {
        var request = new QueryRequest("DRAFT", engine, engine.equals("neo4j") ? "CYPHER" : "SQL",
                body, Map.of(), 15000, 128);
        try {
            switch (engine) {
                case "postgres" -> jdbc.read(engine, request.caseId(), request.timeoutMs(), connection -> {
                    try (var statement = connection.prepareStatement("EXPLAIN "+body)) {
                        statement.setQueryTimeout(15);
                        statement.setMaxRows(128);
                        try (var plan = statement.executeQuery()) {
                            if (!plan.next()) throw new IllegalStateException("Missing PostgreSQL plan");
                            return null;
                        }
                    }
                });
                case "hive" -> hive.explain(request);
                case "neo4j" -> neo4j.explain(request);
                default -> throw invalid("不支持该引擎。");
            }
        } catch (RuntimeException e) {
            throw invalid(engine+" EXPLAIN 未通过，请检查结构或简化需求。");
        }
    }
}

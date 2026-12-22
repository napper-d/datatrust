package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentCompiler.invalid;
import static com.example.datatrust.executor.spi.EngineType.*;

import com.example.datatrust.executor.postgres.PostgresSchemaIntrospector;
import com.example.datatrust.executor.spi.*;
import java.util.*;
import org.springframework.stereotype.Component;

/** Intersect disclosure permissions with live metadata. No metric or query templates. */
@Component
final class NativeCatalog {
    record Schema(Map<String,Map<String,String>> fields, Map<String,List<String>> primaryKeys,
                  List<String> foreignKeys, List<String> inferred, List<String> directions) {
        boolean joins(String left, String right) {
            return foreignKeys.contains(left+"="+right) || foreignKeys.contains(right+"="+left)
                    || inferred.contains(left+"="+right) || inferred.contains(right+"="+left);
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
    // Business vocabulary only. Actual fields and joins must still pass live schema validation.
    static final String DICTIONARY = """
            entity / Entity 是作品，按 entity_id 区分。作品年份是 year。IMDb 作品类别 imdb_title_type 中 movie 表示电影，
            tvSeries 表示剧集。作品不限类别。runtime_minutes 是分钟。person 是人物，entity_person.role 表示在作品中的角色。
            product 指商品，asin 是商品标识。商品分类不同于作品类别和题材。review 是商品评论，rating 是评分。
            用户明确指定其他定义时遵循其要求。以上词义不代表字段一定存在或本次数据中一定有这些值。
            """;

    static final List<String> PROFILES = List.of("entity_person.role","entity_person.sources",
            "entity_genre.source","entity.imdb_title_type","product.v8_class","product_genre.source");
    private final Map<EngineType,SchemaIntrospector> schemas = new EnumMap<>(EngineType.class);
    private final Map<EngineType,QueryExecutor> engines = new EnumMap<>(EngineType.class);

    NativeCatalog(List<SchemaIntrospector> inspectors, List<QueryExecutor> executors) {
        inspectors.forEach(i -> schemas.put(i.engineType(),i));
        executors.forEach(e -> engines.put(e.engineType(),e));
    }

    void explain(AgentPlan.Unit unit) {
        var engine = unit.engine();
        engines.get(engine).explain(new QueryRequest("AGENT-EXPLAIN",engine,
                engine==NEO4J ? QueryLanguage.CYPHER : QueryLanguage.SQL,unit.body(),Map.of(),15000,128));
    }

    Schema inspect(EngineType engine) {
        var inspector = schemas.get(engine);
        if (inspector == null || !engines.containsKey(engine) || engine == FIXTURE)
            throw invalid(engine+" 未配置现场连接。");
        var fields = new TreeMap<String,Map<String,String>>();
        var keys = new TreeMap<String,List<String>>();
        for (var table : inspector.introspect()) {
            var permitted = ACCESS.get(table.name());
            if (permitted == null) continue;
            var columns = new TreeMap<String,String>();
            for (var c : table.columns()) {
                if (permitted.contains(c.name())) columns.put(c.name(),c.type());
            }
            fields.put(table.name(),columns);
            if (!table.primaryKey().isEmpty() && columns.keySet().containsAll(table.primaryKey()))
                keys.put(table.name(),table.primaryKey());
        }
        if (fields.isEmpty()) throw invalid(engine+" 未发现授权结构。");
        var fk = new ArrayList<String>();
        var inferred = new ArrayList<String>();
        var directions = new ArrayList<String>();
        if (inspector instanceof PostgresSchemaIntrospector pg) {
            for (var edge : pg.foreignKeys()) {
                if (Arrays.stream(edge.split("=")).allMatch(endpoint -> exists(fields,endpoint))) fk.add(edge);
            }
        } else if (engine == HIVE) {
            // Only candidate links to a dimension, never arbitrary same-name measures.
            for (var target : List.of("entity.entity_id","genre_dim.genre_id","person.person_id","product.asin")) {
                if (!exists(fields,target)) continue;
                String column = target.substring(target.indexOf('.')+1);
                for (var table : fields.keySet()) {
                    String from = table+"."+column;
                    if (!target.equals(from) && exists(fields,from)) inferred.add(from+"="+target);
                }
            }
        } else if (engine == NEO4J) {
            var rows = probe(NEO4J,"MATCH (a)-[r]->(b) RETURN DISTINCT head(labels(a)) AS src, "
                    +"type(r) AS edge, head(labels(b)) AS dst LIMIT 128",128);
            for (var r : rows) {
                if (fields.containsKey("node:"+r.get(0)) && fields.containsKey("rel:"+r.get(1))
                        && fields.containsKey("node:"+r.get(2)))
                    directions.add(r.get(0)+"-["+r.get(1)+"]->"+r.get(2));
            }
            Collections.sort(directions);
        }
        return new Schema(fields,keys,fk,inferred,directions);
    }

    private static boolean exists(Map<String,Map<String,String>> fields, String path) {
        var parts = path.split("\\.");
        return parts.length == 2 && fields.getOrDefault(parts[0], Map.of()).containsKey(parts[1]);
    }

    Map<String,List<List<Object>>> profile(Schema pg, List<String> paths) {
        // A model can suggest additional fields. Never interpolate them into a probe.
        if (paths.size()>16) throw invalid("分类探查请求过长。");
        var result = new TreeMap<String,List<List<Object>>>();
        for (var path : new LinkedHashSet<>(paths)) {
            if (result.size()==4) break;
            if (pg == null || path==null || !PROFILES.contains(path) || !exists(pg.fields(),path)) continue;
            String[] parts = path.split("\\.");
            result.put(path,probe(POSTGRES,"SELECT "+parts[1]+", count(*) AS n FROM public."+parts[0]+
                    " GROUP BY "+parts[1]+" ORDER BY n DESC LIMIT 12",12));
        }
        return result;
    }

    private List<List<Object>> probe(EngineType engine, String text, int max) {
        var query = new QueryRequest("AGENT-SCHEMA",engine,engine == NEO4J ? QueryLanguage.CYPHER : QueryLanguage.SQL,
                text,Map.of(),15000,max);
        var result = engines.get(engine).execute(query);
        if (!"LIVE".equals(result.evidenceSource()) || result.truncated()) throw invalid("缺少完整的现场结构证据。");
        return result.rows();
    }
}

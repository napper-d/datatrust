package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentPlan.*;
import static com.example.datatrust.executor.spi.EngineType.*;

import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Closed expression vocabulary. Neither the model nor a client supplies identifiers or SQL fragments. */
@Component
class AgentCompiler {
    static ApiException invalid(String why) {
        return new ApiException(ErrorCode.INVALID_REQUEST, why);
    }

    AgentPlan compile(Intent q, String source, MovieCatalog.Definitions catalog) {
        if (q == null || q.domain() == null || q.grouping() == null || q.start() < 1800 ||
                q.start() > q.end() || q.end() > 2200) throw invalid("请指定 1800 至 2200 年内的有效年份区间。");
        validateList(q.engines(), "引擎");
        validateList(q.metrics(), "指标");
        if (q.engines().contains(FIXTURE)) throw invalid("动态查询只支持现场引擎。");
        if (q.genre() != null && !catalog.genres().containsValue(q.genre())) throw invalid("请指定目录内的作品类型。");
        if (q.keyword() != null && !q.keyword().matches("[a-zA-Z0-9 ]{1,60}")) throw invalid("标题关键词仅支持英文、数字和空格。");
        boolean work = q.domain() == Domain.WORK;
        if (work && (!q.metrics().equals(List.of(Metric.COUNT)) || q.grouping() == Grouping.MONTH))
            throw invalid("作品支持按年份、总数或实体明细查询。月度和评分请使用评论数据。");
        if (!work && (q.genre() != null || q.movieOnly() || q.keyword() != null || q.grouping() == Grouping.DETAIL))
            throw invalid("评论统计暂不支持作品筛选或明细。请单独查询电影商品评论量、平均分或评分总和。");

        var mapping = catalog.domains().get(q.domain());
        var units = new ArrayList<Unit>();
        for (var engine : q.engines()) {
            units.add(render(q, engine, Step.MAIN, mapping));
            if ((q.grouping() == Grouping.YEAR || q.grouping() == Grouping.MONTH)
                    && q.metrics().contains(Metric.COUNT)) {
                units.add(render(q, engine, Step.TOTAL, mapping));
            }
        }
        String name = catalog.genres().entrySet().stream().filter(e -> e.getValue().equals(q.genre()))
                .map(Map.Entry::getKey).findFirst().orElse("");
        String desc = q.start() + "–" + q.end() + " 年 · " + mapping.description()
                + (name.isEmpty() ? "" : " · " + name)
                + (q.movieOnly() ? " · 仅 movie" : "")
                + (q.keyword() == null ? "" : " · 片名包含 " + q.keyword())
                + " · " + switch (q.grouping()) {
                    case YEAR -> "逐年";
                    case MONTH -> "逐月";
                    case TOTAL -> "全段合计";
                    case DETAIL -> "作品明细";
                };
        return new AgentPlan(q, source, desc, units, null);
    }

    private static void validateList(List<?> xs, String field) {
        if (xs == null || xs.isEmpty() || xs.stream().anyMatch(java.util.Objects::isNull)
                || xs.stream().distinct().count() != xs.size()) throw invalid(field + "列表缺失或重复。");
    }

    private Unit render(Intent q, EngineType engine, Step step, MovieCatalog.Mapping mapping) {
        boolean graph = engine == NEO4J;
        boolean hive = engine == HIVE;
        boolean work = q.domain() == Domain.WORK;
        String schema = hive ? "movie_dw." : "public.";
        var deps = new ArrayList<>(graph ? mapping.graph() : mapping.sql());
        var params = new LinkedHashMap<String,Object>();
        params.put("start_year", q.start());
        params.put("end_year", q.end());
        String from;
        String year;
        String month = "";
        var filters = new ArrayList<String>();
        if (work) {
            from = graph ? "(e:Entity)" : schema + "entity e";
            year = "e.year";
            if (q.genre() != null) {
                from += graph ? "-[link:HAS_GENRE]->(g:Genre)"
                        : "\nJOIN " + schema + "entity_genre g ON g.entity_id = e.entity_id";
                deps.addAll(graph ? List.of("rel:HAS_GENRE","node:Genre") : List.of("entity_genre"));
                filters.add("g.genre_id = " + bind(engine, "genre"));
                filters.add((graph ? "link" : "g") + ".source = 'imdb'");
                params.put("genre", q.genre());
            }
            if (q.movieOnly()) filters.add("e.imdb_title_type = 'movie'");
            if (q.keyword() != null) {
                params.put("keyword", q.keyword().toLowerCase(java.util.Locale.ROOT));
                String p = bind(engine, "keyword");
                filters.add(graph ? "toLower(e.display_title) CONTAINS " + p :
                        hive ? "instr(lower(e.display_title), " + p + ") > 0" :
                        "strpos(lower(e.display_title), " + p + ") > 0");
            }
        } else {
            from = graph ? "(:Reviewer)-[r:REVIEWED]->(p:Product)"
                    : schema + "review r\nJOIN " + schema + "product p ON p.asin = r.asin";
            filters.add("p.v8_class = 'movie'");
            year = graph ? "toInteger(left(r.review_date, 4))" : hive ? "year(r.review_date)"
                    : "CAST(left(r.review_date, 4) AS integer)";
            month = graph ? "toInteger(substring(r.review_date, 5, 2))" : hive ? "month(r.review_date)"
                    : "CAST(substring(r.review_date, 6, 2) AS integer)";
        }
        String scope = hive && !work ? "r.review_year" : year;
        filters.add(scope + " >= " + bind(engine, "start_year"));
        filters.add(scope + " <= " + bind(engine, "end_year"));
        if (hive && !work) filters.add("r.review_date IS NOT NULL");

        Grouping group = step == Step.TOTAL ? Grouping.TOTAL : q.grouping();
        var dimensions = new LinkedHashMap<String,String>();
        if (group == Grouping.YEAR || group == Grouping.MONTH) dimensions.put("year", year);
        if (group == Grouping.MONTH) dimensions.put("month", month);
        if (group == Grouping.DETAIL) dimensions.put("entity_id", "e.entity_id");
        var fields = new LinkedHashMap<>(dimensions);
        if (group != Grouping.DETAIL) {
            for (Metric m : step == Step.TOTAL ? List.of(Metric.COUNT) : q.metrics()) {
                switch (m) {
                    case COUNT -> fields.put(work ? "entity_count" : "review_count",
                            work ? "count(DISTINCT e.entity_id)" : "count(*)");
                    case AVG -> fields.put("avg_rating", "avg(r.rating)");
                    case SUM -> fields.put("rating_sum", "sum(r.rating)");
                }
            }
        }
        String select = (group == Grouping.DETAIL ? "DISTINCT " : "") +
                String.join(", ", fields.entrySet().stream().map(e -> e.getValue() + " AS " + e.getKey()).toList());
        String where = "\nWHERE " + String.join("\n  AND ", filters);
        String body = graph ? "MATCH " + from + where + "\nRETURN " + select
                : "SELECT " + select + "\nFROM " + from + where;
        if (!dimensions.isEmpty()) {
            if (!graph && group != Grouping.DETAIL) body += "\nGROUP BY " + String.join(", ", dimensions.values());
            body += "\nORDER BY " + String.join(", ", dimensions.keySet());
        }
        return new Unit(engine, step, body, params, List.copyOf(fields.keySet()), deps);
    }

    private static String bind(EngineType engine, String key) {
        return switch (engine) {
            case POSTGRES -> ":" + key;
            case HIVE -> "{" + key + "}";
            case NEO4J -> "$" + key;
            default -> throw invalid("未知引擎");
        };
    }
}

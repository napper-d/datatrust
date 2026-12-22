package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentCompiler.invalid;
import static com.example.datatrust.agent.AgentPlan.*;
import static com.example.datatrust.executor.spi.EngineType.*;

import com.example.datatrust.executor.spi.EngineType;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

@Service
class IntentPlanner {
    private static final Pattern YEAR = Pattern.compile("(?<!\\d)\\d{4}(?!\\d)");
    private static final Pattern KEYWORD = Pattern.compile("(?:片名|标题|关键词)(?:中|里)?(?:包含|含有|含|为|是)?\\s*[“\"‘']?([A-Za-z0-9 ]+)");
    private final MovieCatalog catalog;
    private final AgentCompiler compiler;
    private final ModelGateway model;

    IntentPlanner(MovieCatalog catalog, AgentCompiler compiler, ModelGateway model) {
        this.catalog = catalog;
        this.compiler = compiler;
        this.model = model;
    }

    static void validatePrompt(String prompt) {
        if (prompt == null || prompt.isBlank() || prompt.length() > 1200) throw invalid("请输入 1 至 1200 字的查询要求。");
        if (has(prompt.toLowerCase(Locale.ROOT), "删除|写入|清空|建表|改表|修改数据|更新数据|\\b(drop|insert|update|delete|alter|truncate)\\b"))
            throw invalid("测试工作台只支持只读查询。");
    }

    AgentPlan plan(String prompt, AgentPlan parent) {
        validatePrompt(prompt);
        var definitions = catalog.load();
        Intent old = parent == null ? null : parent.intent();
        if (!model.enabled()) return compiler.compile(local(prompt, old, definitions),"LOCAL",definitions);
        var response = model.interpret(prompt, old, definitions);
        var plan = compiler.compile(response.intent(), "LLM", definitions);
        return new AgentPlan(plan.intent(), plan.planner(), plan.description(), plan.units(), response.usage());
    }

    // Compact offline grammar. Unknown business operations ask for clarification.
    static Intent local(String prompt, Intent old, MovieCatalog.Definitions catalog) {
        String s = prompt.toLowerCase(Locale.ROOT);
        if (has(s, "导演|演员|排行|前\\s*\\d|top\\s*\\d|季度|每周|每[天日]|最近|今年|去年|同比|环比|中位|最大|最小|高于|低于|不含|排除|除了|随机|占比|百分|至少|超过|少于|大于|小于|按类型|每种|分别按|[<>]|\\d+月|[年\\d](之前|之后|以前|以后)|\\b(sqlite|mysql)\\b"))
            throw invalid("离线模式无法完整表达这些条件。支持指定年份范围、单一 IMDb 类型、作品数、评论数、评分均值或总和。");
        var genres = catalog.genres().entrySet().stream()
                .filter(e -> s.contains(e.getKey()) || s.contains(e.getValue().toLowerCase(Locale.ROOT)))
                .map(java.util.Map.Entry::getValue).distinct().toList();
        if (genres.size() > 1) throw invalid("首版每次支持一个 IMDb 类型，请选择一个类型。");
        boolean review = has(s, "评论|评分|均分|平均分|review|rating");
        boolean work = !genres.isEmpty() || has(s, "作品|电影|影片|片名|标题|实体|movie|关键词");
        var years = YEAR.matcher(s).results().map(m -> Integer.valueOf(m.group())).toList();
        if (years.size() > 2) throw invalid("请指定一段连续年份。");
        var engines = new ArrayList<EngineType>();
        if (has(s, "postgres|(?<![a-z])pg(?![a-z])")) engines.add(POSTGRES);
        if (has(s, "hive|spark")) engines.add(HIVE);
        if (has(s, "neo4j|图数据库|图库")) engines.add(NEO4J);
        boolean all = has(s, "三库|三个库|三个数据库|三引擎|三个引擎|全部引擎|另外两个|所有库|所有引擎");
        if (!all && old != null && has(s, "再加|加上|追加|也用|同时用")) {
            for (var e : old.engines()) if (!engines.contains(e)) engines.add(e);
        }
        if (all || (engines.isEmpty() && old == null)) engines = new ArrayList<>(List.of(POSTGRES,HIVE,NEO4J));
        else if (engines.isEmpty()) engines.addAll(old.engines());

        if (old == null && !review && !work) throw invalid("要统计作品还是评论？例如“按年核对 2000 到 2010 年的剧情片数量”。");
        if (old != null && !work && !review && years.isEmpty() && !all
                && !has(s, "pg|postgre|neo4j|hive|spark|三库|图数据库|图库|按年|每年|逐年|按月|每月|逐月|明细|差异|合计|总数|全部类型|不限类型|不分组|重新执行"))
            throw invalid("没有识别出要修改的条件。请指定年份、作品类型、分组或目标引擎。");
        Domain domain = review ? Domain.REVIEW : work ? Domain.WORK : old.domain();
        boolean reuse = old != null && old.domain() == domain;
        int start = old == null ? 1900 : old.start();
        int end = old == null ? 2030 : old.end();
        if (years.size() == 2) {
            start = years.getFirst();
            end = years.getLast();
        } else if (!years.isEmpty()) {
            if (!has(s, "延到|延长到|截至|结束年份|改到|扩展到")) start = years.getFirst();
            if (!has(s, "起始年份|开始年份|年起")) end = years.getFirst();
        }
        Grouping group = reuse ? old.grouping() : Grouping.YEAR;
        if (has(s, "明细|列出不同|调查差异|查差异|下钻|多出来|少了哪")) group = Grouping.DETAIL;
        else if (has(s, "每个?月|按月|逐月|月度|分月")) group = Grouping.MONTH;
        else if (has(s, "每年|按年|逐年|年度|分年|各年|一年")) group = Grouping.YEAR;
        else if (has(s, "不分组|合计|总数|一共|总计|共多少")) group = Grouping.TOTAL;
        String genre = genres.isEmpty() ? (reuse ? old.genre() : null) : genres.getFirst();
        if (has(s,"全部类型|不限类型|去掉类型")) genre = null;
        boolean movie = has(s, "仅\\s*movie|只.*movie|仅限电影|只看院线|仅限.*movie")
                || (reuse && old.movieOnly() && !has(s,"全部作品|数仓口径|不限作品"));
        var matcher = KEYWORD.matcher(prompt);
        String keyword = reuse ? old.keyword() : null;
        if (matcher.find()) keyword = matcher.group(1).strip();
        else if (has(s, "标题|片名|关键词")) throw invalid("请用“片名包含 Harry”指定英文关键词。");
        var metrics = new ArrayList<Metric>();
        if (has(s, "评论(量|数|总|条)|条数|多少条|评论的数量|评论的总数")) metrics.add(Metric.COUNT);
        if (has(s, "均分|平均|均值|avg")) metrics.add(Metric.AVG);
        if (has(s, "评分(总和|之和|合计)|总评分|sum")) metrics.add(Metric.SUM);
        if (metrics.isEmpty()) metrics.addAll(reuse ? old.metrics() : List.of(Metric.COUNT));
        return new Intent(domain, group, start, end, genre, movie, keyword, metrics, engines);
    }

    private static boolean has(String s, String pattern) {
        return Pattern.compile(pattern).matcher(s).find();
    }
}

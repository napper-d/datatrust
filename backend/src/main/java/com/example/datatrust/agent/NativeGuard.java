package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentCompiler.invalid;

import com.example.datatrust.executor.spi.EngineType;
import java.util.*;
import java.util.regex.Pattern;

/** Closed grammar, shared by planning and replay. Consume every token, including the query tail. */
final class NativeGuard {
    private static final Pattern TOKEN = Pattern.compile(
            "\\s+|[A-Za-z][A-Za-z0-9_]{0,62}|[0-9]+(?:\\.[0-9]+)?|'[\\p{L}\\p{N} _.,%&-]{0,100}'|->|<-|<>|!=|<=|>=|[=><.,:*()\\[\\]-]");
    private static final Set<String> FUNCTIONS = Set.of("count","sum","min","max","avg","round","coalesce",
            "lower","upper","left","substring","year","month","tointeger","tofloat","tolower","toupper");
    private final String source;
    private final List<Integer> offsets = new ArrayList<>();
    private final Map<String,String> values = new LinkedHashMap<>();
    private Map<String,String> sources;
    private int from;
    private int where = -1;
    private int end;
    private boolean filteredGroups;
    private final List<String> tokens = new ArrayList<>();
    private final Map<String,String> bindings = new LinkedHashMap<>();
    private final Set<String> dependencies = new LinkedHashSet<>();
    private final NativeCatalog.Schema schema;
    private final EngineType engine;
    private final boolean graph;
    private Set<String> projected = Set.of();
    private int pos;
    private int hops;
    record Checked(List<String> dependencies, int limit, List<String> order) {}

    NativeGuard(EngineType engine, NativeCatalog.Schema schema, String text) {
        this.source = text;
        this.engine = engine;
        this.graph = engine == EngineType.NEO4J;
        this.schema = schema;
        require(text != null && text.length() <= 5000 && !text.contains("--"), "语句过长或含注释");
        var matcher = TOKEN.matcher(text);
        int end = 0;
        while (matcher.find()) {
            require(matcher.start()==end && tokens.size()<600,"非法字符或语句过长");
            if (!matcher.group().isBlank()) {
                offsets.add(matcher.start());
                tokens.add(matcher.group());
            }
            end = matcher.end();
        }
        offsets.add(text.length());
        require(end == text.length(), "非法字符");
    }

    Checked check(List<String> columns, List<String> keys, boolean ordered) {
        require(!columns.isEmpty() && columns.size()<=12 && unique(columns) && unique(keys) && columns.containsAll(keys),
                "输出列或比较键无效");
        if (graph) cypher(columns);
        else sql(columns);
        var order = new ArrayList<String>();
        if (eat("ORDER")) {
            expect("BY");
            do {
                String col = id();
                require(columns.contains(col),"排序须引用输出别名");
                boolean desc = eat("DESC");
                if (!desc) eat("ASC");
                order.add(col+(desc ? " DESC" : " ASC"));
            } while (eat(","));
        }
        require(ordered == !order.isEmpty(),"ordered 与 ORDER BY 不一致");
        int limit = 0;
        if (eat("LIMIT")) {
            require(ordered && peek().matches("[1-9][0-9]{0,2}"),"Top N 需要排序和正整数");
            limit = Integer.parseInt(next());
            require(limit<=500,"最多返回 500 行");
        }
        if (limit>0) {
            for (var key : keys)
                require(order.contains(key+" ASC") || order.contains(key+" DESC"),"Top N 须按比较键打破并列");
        }
        require(pos==tokens.size(),"不支持的查询尾部");
        return new Checked(List.copyOf(dependencies),limit,List.copyOf(order));
    }

    // Preserve the original comparisons and constants when an execution error triggers a rewrite.
    List<String> constraints() {
        var result = new ArrayList<String>();
        for (var token : tokens) {
            if (token.startsWith("'") || Character.isDigit(token.charAt(0))) result.add(token);
            else if (Set.of("=","!=","<>",">","<",">=","<=","IS","NOT","NULL","LIKE","IN","CONTAINS",
                    "AND","OR","DISTINCT","HAVING","WHERE").contains(token.toUpperCase(Locale.ROOT)))
                result.add(token.toUpperCase(Locale.ROOT));
        }
        return result;
    }

    /** Raw spans belong to the parsed statement. Derived queries are parsed again before use. */
    NativeShape shape() {
        return new NativeShape(engine,Map.copyOf(values),sources,span(from,where<0 ? end : where),
                where<0 ? "" : span(where+1,end),filteredGroups);
    }

    // Only a single literal on the right side of a parsed WHERE comparison can be bound.
    String bindFilter(String marker, String literal) {
        int i=tokens.indexOf(marker);
        require(where>=0 && i>where+1 && i<end && i==tokens.lastIndexOf(marker)
                && Set.of("=","!=","<>",">","<",">=","<=").contains(tokens.get(i-1)),
                "必须在 WHERE 比较条件右侧使用一次指定的占位值");
        return source.substring(0,offsets.get(i))+literal+source.substring(offsets.get(i)+marker.length());
    }

    private String span(int start, int stop) {
        return source.substring(offsets.get(start),offsets.get(stop)).strip();
    }

    private void filters() {
        sources=Map.copyOf(bindings);
        if (is("WHERE")) {
            where = pos++;
            condition(0);
        }
        end = pos;
    }

    private void sql(List<String> columns) {
        expect("SELECT");
        eat("DISTINCT");
        int start = pos;
        while (!is("FROM") && pos<tokens.size()) pos++;
        from = pos;
        expect("FROM");
        table();
        while (is("JOIN") || is("INNER")) {
            eat("INNER");
            expect("JOIN");
            require(++hops<=4,"JOIN 超过 4 次");
            var alias = table();
            expect("ON");
            boolean first = peek().equals(alias);
            var left = field();
            expect("=");
            require(first != peek().equals(alias),"JOIN 必须连接新表与已绑定的表");
            var right = field();
            require(schema.joins(left,right),left+"="+right+" 未出现在结构图中，请经共同引用的维表连接");
        }
        int tail = pos;
        pos = start;
        require(projections().equals(columns),"SELECT 的别名与输出约定不一致");
        expect("FROM");
        pos = tail;
        filters();
        if (eat("GROUP")) {
            expect("BY");
            do { expression(0); } while (eat(","));
        }
        if (eat("HAVING")) { filteredGroups=true; condition(0); }
    }

    private String table() {
        expect(engine == EngineType.POSTGRES ? "public" : "movie_dw");
        expect(".");
        String name = id();
        eat("AS");
        String alias = id();
        bind(alias,name);
        return alias;
    }

    private void cypher(List<String> columns) {
        expect("MATCH");
        do {
            int before = bindings.size();
            var old = Set.copyOf(bindings.keySet());
            String node = node();
            boolean connected = before==0 || old.contains(node);
            while (is("-") || is("<-")) {
                require(++hops<=4,"关系超过 4 跳");
                boolean reverse = eat("<-");
                if (!reverse) expect("-");
                expect("[");
                var alias = is(":") ? null : id();
                expect(":");
                var relation = id();
                bind(alias,"rel:"+relation);
                expect("]");
                expect(reverse ? "-" : "->");
                String other = node();
                connected |= old.contains(other);
                var from = bindings.get(reverse ? other : node).substring(5);
                var to = bindings.get(reverse ? node : other).substring(5);
                require(schema.directions().contains(from+"-["+relation+"]->"+to),"未观测到该关系方向");
                node = other;
            }
            require(connected && bindings.size()>before,"模式必须连通并绑定新变量");
        } while (eat(",") || eat("MATCH"));
        filters();
        if (eat("WITH")) {
            projected = Set.copyOf(projections());
            bindings.clear();
            if (eat("WHERE")) { filteredGroups=true; condition(0); }
        }
        expect("RETURN");
        eat("DISTINCT");
        require(projections().equals(columns),"RETURN 的别名与输出约定不一致");
    }

    private String node() {
        expect("(");
        var alias = id();
        if (eat(":")) {
            var name = "node:"+id();
            if (!bindings.containsKey(alias)) bind(alias,name);
            require(name.equals(bindings.get(alias)),"节点标签不符");
        }
        require(bindings.getOrDefault(alias,"").startsWith("node:"),"新节点必须带标签");
        expect(")");
        return alias;
    }

    private void bind(String alias, String name) {
        require(schema.fields().containsKey(name),"未知或未授权的对象");
        require(alias==null || bindings.putIfAbsent(alias,name)==null,"重复的变量名");
        dependencies.add(name);
    }

    private String field() {
        var table = bindings.get(id());
        expect(".");
        var name = id();
        require(table != null && schema.fields().get(table).containsKey(name),"未知或未授权的字段");
        return table+"."+name;
    }

    private List<String> projections() {
        var names = new ArrayList<String>();
        do {
            int start = pos;
            expression(0);
            boolean grounded = false;
            for (int i=start; i<pos; i++) {
                String token = tokens.get(i);
                if (".".equals(token) || "*".equals(token) || projected.contains(token)) grounded=true;
            }
            require(grounded,"不支持只输出常量");
            String expression = span(start,pos);
            if (eat("AS")) names.add(id());
            else {
                require(pos==start+1 && projected.contains(tokens.get(start)),"每列需要 AS 别名");
                names.add(tokens.get(start));
            }
            values.put(names.getLast(),projected.contains(expression) ? values.get(expression) : expression);
        } while (eat(","));
        require(unique(names) && names.stream().allMatch(n -> n.matches("[a-z][a-z0-9_]{0,47}")),"别名须唯一且小写");
        return names;
    }

    private void expression(int depth) {
        require(depth<8,"表达式嵌套过深");
        if (literal()) return;
        if (projected.contains(peek())) { pos++; return; }
        if (pos+1<tokens.size() && tokens.get(pos+1).equals("(")) {
            String f = id().toLowerCase(Locale.ROOT);
            require(FUNCTIONS.contains(f),"函数不受支持");
            expect("(");
            if (!("count".equals(f) && eat("*"))) {
                eat("DISTINCT");
                do { expression(depth+1); } while (eat(","));
            }
            expect(")");
        } else field();
    }

    private void condition(int depth) {
        require(depth<8,"条件嵌套过深");
        do {
            if (eat("(")) {
                condition(depth+1);
                expect(")");
                continue;
            }
            expression(0);
            if (eat("IS")) {
                eat("NOT");
                expect("NULL");
            } else if (eat("IN")) {
                expect(graph ? "[" : "(");
                do { require(literal(),"IN 只支持常量"); } while (eat(","));
                expect(graph ? "]" : ")");
            } else {
                require(Set.of("=","!=","<>",">","<",">=","<=",graph ? "CONTAINS" : "LIKE")
                        .contains(next().toUpperCase(Locale.ROOT)),"不支持的比较运算");
                expression(0);
            }
        } while (eat("AND") || eat("OR"));
    }

    private boolean literal() {
        if (!peek().startsWith("'") && !peek().matches("[0-9]{1,16}(\\.[0-9]{1,10})?")) return false;
        pos++;
        return true;
    }
    private static boolean unique(List<String> names) { return new HashSet<>(names).size()==names.size(); }
    private String id() {
        var id = next();
        require(id.matches("[A-Za-z][A-Za-z0-9_]*"),"需要标识符");
        return id;
    }
    private String peek() { return pos<tokens.size() ? tokens.get(pos) : ""; }
    private String next() { require(pos<tokens.size(),"语句不完整"); return tokens.get(pos++); }
    private boolean is(String word) { return word.equalsIgnoreCase(peek()); }
    private boolean eat(String word) { if (!is(word)) return false; pos++; return true; }
    private void expect(String word) { require(eat(word),"需要 "+word); }
    private void require(boolean valid, String error) {
        if (!valid) throw invalid(engine+" 第 "+(pos+1)+" 个词附近未通过只读检查，"+error+"。");
    }
}

package com.example.datatrust.draft;

import static com.example.datatrust.draft.ContractDraft.invalid;

import java.util.*;
import java.util.regex.Pattern;

/** Closed grammar for movie-dw drafts. Consume every token, including the query tail. */
final class NativeGuard {
    private static final Pattern TOKEN = Pattern.compile(
            "\\s+|[A-Za-z][A-Za-z0-9_]{0,62}|[0-9]+(?:\\.[0-9]+)?|'[\\p{L}\\p{N} _.,%&-]{0,100}'|->|<-|<>|!=|<=|>=|[=><.,:*()\\[\\]-]");
    private static final Set<String> FUNCTIONS = Set.of("count","sum","min","max","avg","round","coalesce",
            "lower","upper","left","substring","year","month","tointeger","tofloat","tolower","toupper");
    private final List<String> tokens = new ArrayList<>();
    private final Map<String,String> bindings = new LinkedHashMap<>();
    private final Set<String> dependencies = new LinkedHashSet<>();
    private final NativeCatalog.Schema schema;
    private final String engine;
    private final boolean graph;
    private Set<String> projected = Set.of();
    private int pos;
    private int hops;

    NativeGuard(String engine, NativeCatalog.Schema schema, String text) {
        this.engine = engine;
        this.graph = engine.equals("neo4j");
        this.schema = schema;
        require(text != null && text.length() <= 5000 && !text.contains("--"), "语句过长或含注释");
        var matcher = TOKEN.matcher(text);
        int end = 0;
        while (matcher.find()) {
            require(matcher.start()==end && tokens.size()<600,"非法字符或语句过长");
            if (!matcher.group().isBlank()) {
                tokens.add(matcher.group());
            }
            end = matcher.end();
        }
        require(end == text.length(), "非法字符");
    }

    List<String> check(List<String> columns, List<String> keys) {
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
        expect("LIMIT");
        require(peek().matches("[1-9][0-9]{0,2}"),"需要正整数 LIMIT");
        int limit = Integer.parseInt(next());
        require(limit<=500,"最多返回 500 行");
        require(!keys.isEmpty() || limit==1,"多行结果需要比较键");
        for (var key : keys)
            require(order.contains(key+" ASC") || order.contains(key+" DESC"),"须按比较键打破并列");
        require(pos==tokens.size(),"不支持的查询尾部");
        return List.copyOf(dependencies);
    }

    private void filters() {
        if (eat("WHERE")) condition(0);
    }

    private void sql(List<String> columns) {
        expect("SELECT");
        eat("DISTINCT");
        int start = pos;
        while (!is("FROM") && pos<tokens.size()) pos++;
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
        if (eat("HAVING")) { condition(0); }
    }

    private String table() {
        expect(engine.equals("postgres") ? "public" : "movie_dw");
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
                require(schema.directions().contains(from+"-["+relation+"]->"+to),"未授权该关系方向");
                node = other;
            }
            require(connected && bindings.size()>before,"模式必须连通并绑定新变量");
        } while (eat(",") || eat("MATCH"));
        filters();
        if (eat("WITH")) {
            projected = Set.copyOf(projections());
            bindings.clear();
            if (eat("WHERE")) { condition(0); }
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
        require(table != null && schema.fields().get(table).contains(name),"未知或未授权的字段");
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
            if (eat("AS")) names.add(id());
            else {
                require(pos==start+1 && projected.contains(tokens.get(start)),"每列需要 AS 别名");
                names.add(tokens.get(start));
            }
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

package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentPlan.*;
import com.example.datatrust.executor.spi.EngineType;
import java.util.*;
import java.util.regex.Pattern;

/** Group filters and projections extracted from a fully validated statement. */
record NativeShape(EngineType engine, Map<String,String> expressions, Map<String,String> sources, String from, String where, boolean filteredGroups) {
    private static final Pattern COUNT = Pattern.compile("(?i)count\\s*\\(\\s*(distinct\\s+)?(\\*|\\w+\\.\\w+)\\s*\\)");
    private static final Pattern SCALAR = Pattern.compile("(?i)(avg|sum|min|max|count)\\s*\\(\\s*(\\w+)\\.(\\w+)\\s*\\)");
    private static final Pattern METRIC = Pattern.compile("(?i)\\b(count|sum|avg|min|max)\\s*\\(\\s*(distinct\\s+)?");
    record Parsed(NativeGuard.Checked checked, NativeShape shape) {}

    static Parsed parse(Unit unit, NativeSpec spec) {
        var guard = new NativeGuard(unit.engine(),spec.schemas().get(unit.engine()),unit.body());
        var checked = guard.check(unit.columns(),spec.keys(),spec.ordered());
        return new Parsed(checked,guard.shape());
    }

    String metric(String alias) {
        var matcher = METRIC.matcher(expressions.getOrDefault(alias,""));
        if (!matcher.find()) return "";
        return matcher.group(1).toLowerCase(Locale.ROOT)+(matcher.group(2)==null ? "" : " distinct");
    }

    boolean count(String alias) {
        return COUNT.matcher(expressions.getOrDefault(alias,"")).matches();
    }

    // A distinct primary key cannot occur in multiple groups of the same relation.
    boolean groupsByOwnKey(String column, List<String> keys, NativeCatalog.Schema schema) {
        var count=COUNT.matcher(expressions.getOrDefault(column,""));
        if (keys.isEmpty() || !count.matches() || count.group(1)==null || "*".equals(count.group(2))) return false;
        String[] field=count.group(2).split("[.]");
        String table=sources.get(field[0]);
        if (table==null || !schema.primaryKeys().getOrDefault(table,List.of()).equals(List.of(field[1]))) return false;
        return keys.stream().allMatch(k -> expressions.getOrDefault(k,"").matches(Pattern.quote(field[0])+"\\.\\w+"));
    }

    Unit total(String column, NativeSpec spec) {
        if (filteredGroups || !count(column) || spec.keys().isEmpty()) return null;
        return derive(expressions.get(column)+" AS "+column, List.of(column), "",spec,Step.TOTAL);
    }

    // Infer a detail key only when the metric's source has one declared primary key.
    // Reuse the key name in Hive/the graph only after checking the actual property.
    String detailKey(String column, NativeSpec spec) {
        var count=COUNT.matcher(expressions.getOrDefault(column,""));
        if (count.matches() && count.group(1)!=null && !"*".equals(count.group(2)))
            return count.group(2).split("[.]")[1];
        if (engine!=EngineType.POSTGRES) return null;
        var scalar=SCALAR.matcher(expressions.getOrDefault(column,""));
        if (!scalar.matches()) return null;
        var table=sources.get(scalar.group(2));
        if (table==null) return null;
        var keys=spec.schemas().get(engine).primaryKeys().getOrDefault(table,List.of());
        return keys.size()==1 ? keys.getFirst() : null;
    }

    Unit detail(String keyName, String column, NativeSpec spec, List<String> columns, List<Object> row) {
        var match = COUNT.matcher(expressions.getOrDefault(column,""));

        var predicates = new ArrayList<String>();
        String output;
        List<String> fields;
        if (match.matches() && match.group(1)!=null && !"*".equals(match.group(2))) {
            if (!match.group(2).endsWith("."+keyName)) return null;
            output="DISTINCT "+match.group(2)+" AS detail_id";
            fields=List.of("detail_id");
        } else {
            var scalar=SCALAR.matcher(expressions.getOrDefault(column,""));
            if (!scalar.matches()) return null;
            String alias=scalar.group(2);
            String value=alias+"."+scalar.group(3);
            var name=sources.get(alias);
            if (name==null || !spec.schemas().get(engine).fields().get(name).containsKey(keyName)) return null;
            output=alias+"."+keyName+" AS detail_id, "+value+" AS detail_value";
            fields=List.of("detail_id","detail_value");
            predicates.add(value+" IS NOT NULL");
        }
        for (var key : spec.keys()) {
            String field = expressions.get(key);
            if (field==null || !field.matches("\\w+\\.\\w+")) return null;
            Object raw = row.get(columns.indexOf(key));
            if (raw==null) predicates.add(field+" IS NULL");
            else if (raw instanceof Number && raw.toString().matches("[0-9]{1,16}")) predicates.add(field+" = "+raw);
            else if (raw instanceof String text && text.matches("[\\p{L}\\p{N} _.,%&-]{1,100}"))
                predicates.add(field+" = '"+text+"'");
            else return null;
        }
        return derive(output,fields,
                String.join(" AND ",predicates),spec,Step.MAIN);
    }

    private Unit derive(String output, List<String> columns, String extra, NativeSpec spec, Step step) {
        var predicates = new ArrayList<String>();
        if (!where.isEmpty()) predicates.add("("+where+")");
        if (!extra.isEmpty()) predicates.add("("+extra+")");
        String base = from+(predicates.isEmpty() ? "" : " WHERE "+String.join(" AND ",predicates));
        String body = engine==EngineType.NEO4J ? base+" RETURN "+output : "SELECT "+output+" "+base;
        var checked = new NativeGuard(engine,spec.schemas().get(engine),body)
                .check(columns,step==Step.TOTAL ? List.of() : columns,false);
        return new Unit(engine,step,body,Map.of(),columns,checked.dependencies());
    }
}

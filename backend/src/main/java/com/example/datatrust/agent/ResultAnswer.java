package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentPlan.*;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.regex.*;

/** Bind answer fields to the selected run locally. Never add cells to the model prompt. */
final class ResultAnswer {
    record View(String text, Map<String,String> labels, boolean verification, boolean single, boolean attention) {}
    record Calculation(String operation, String column, String filterColumn, String filterValue, Integer position) {}
    private static final Pattern SLOT = Pattern.compile("\\{([a-z][a-z0-9_]{0,47})}");
    private final List<String> columns;
    private final Map<String,String> labels = new LinkedHashMap<>();
    private final List<JsonNode> rows = new ArrayList<>();
    private final View view;

    ResultAnswer(AgentPlan plan, AgentRepository.Run run) {
        var main = plan.units().stream().filter(u -> u.step()==Step.MAIN).toList();
        columns = main.getFirst().columns();
        var display = plan.nativeSpec()==null ? null : plan.nativeSpec().display();
        for (var column : columns) {
            String label = display==null || display.labels()==null ? null : display.labels().get(column);
            labels.put(column,label!=null && label.matches("[\\p{L}\\p{N} _（）()/%·-]{1,32}") ? label : column);
        }
        var issue = collect(main,run);
        boolean verification = display==null ? main.size()<plan.units().size() || (run.report()!=null && !run.report().path("totals").isEmpty()) : display.verification();
        if (issue!=null) {
            view = new View(issue,labels,verification,false,true);
        } else if (rows.isEmpty()) {
            view = new View("没有找到符合条件的记录。",labels,verification,false,false);
        } else {
            boolean ordered = plan.nativeSpec()!=null && plan.nativeSpec().ordered();
            String text = display!=null && (rows.size()==1 || ordered) ? render(display.sentence()) : null;
            if (text==null) {
                if (rows.size()==1 && columns.size()==1 && display==null) {
                    String subject = plan.description().split("[：:，。；]",2)[0].replaceFirst("^统计","");
                    text = (subject.matches("[\\p{IsHan}]{2,14}") ? subject : "查询结果")+"为 "+cell(rows.getFirst().get(0))+"。";
                } else if (rows.size()==1) text = describe(rows.getFirst())+"。";
                else if (ordered && main.getFirst().body().matches("(?is).*\\bLIMIT\\s+[0-9]+\\s*$"))
                    text = "排在首位的结果中，"+describe(rows.getFirst())+"。";
                else text = "共查到 "+rows.size()+" 条结果。";
            }
            var total = confirmedTotal(run.report(),main.size());
            if (total!=null) text = "分组合计与单独查询的总数均为 "+total+"。";
            view = new View(text,labels,verification,rows.size()==1,false);
        }
    }

    View view() { return view; }
    List<JsonNode> verifiedRows() { return view.attention() ? List.of() : List.copyOf(rows); }

    // An explicit sum check is required. Distinct counts of arbitrary groups need not be additive.
    private static String confirmedTotal(JsonNode report,int engines) {
        var confirmed = new HashSet<String>();
        String total = null;
        for (var assertion : report.path("assertions")) {
            if (!"TOTAL".equals(assertion.at("/rule/kind").asText()) ||
                    !"PASS".equals(assertion.path("status").asText())) continue;
            var match = Pattern.compile("分组合计 ([0-9]+) / 独立总数 ([0-9]+)").matcher(assertion.path("observed").asText(""));
            if (!match.matches() || !match.group(1).equals(match.group(2)) ||
                    (total!=null && !total.equals(match.group(1)))) return null;
            total = match.group(1);
            confirmed.add(assertion.path("engine").asText());
        }
        return confirmed.size()==engines ? total : null;
    }

    private String collect(List<Unit> main, AgentRepository.Run run) {
        var report = run.report();
        if (!"DONE".equals(run.status()) || report==null) return "还没有完成的结果。";
        if (report.path("incomplete").asBoolean(true)) return "查询结果不完整，暂时无法给出可靠答案。";
        var expected = new HashSet<>(main.stream().map(Unit::engine).map(Enum::name).toList());
        var sources = new LinkedHashMap<String,JsonNode>();
        for (var r : report.path("results")) {
            if (!"MAIN".equals(r.path("step").asText())) continue;
            var engine = r.path("engine").asText();
            if (!expected.remove(engine) || r.hasNonNull("error") || r.path("truncated").asBoolean(true)
                    || !"LIVE".equals(r.path("source").asText()) || !r.path("rows").isArray()
                    || r.path("columns").size()!=columns.size()) return "部分数据源没有返回完整结果。";
            for (int i=0; i<columns.size(); i++)
                if (!columns.get(i).equals(r.path("columns").path(i).asText())) return "结果列与查询不匹配。";
            for (var row : r.path("rows"))
                if (!row.isArray() || row.size()!=columns.size()) return "结果列不完整。";
            sources.put(engine,r.path("rows"));
        }
        if (!expected.isEmpty() || sources.size()!=main.size()) return "部分数据源没有返回结果。";
        int matches=0;
        for (var check : report.path("checks")) {
            if (!check.path("matched").asBoolean()) return "核对发现差异，请查看各库结果。";
            matches++;
        }
        if (matches<main.size()*(main.size()-1)/2) return "缺少完整的跨库比较，暂时无法给出统一答案。";
        for (var assertion : report.path("assertions"))
            if (!"PASS".equals(assertion.path("status").asText())) return "有验证条件未通过，请查看明细。";
        sources.values().iterator().next().forEach(rows::add);
        return null;
    }

    private String render(String template) {
        if (template==null || template.length()>150) return null;
        var matcher = SLOT.matcher(template);
        var filled = new StringBuilder();
        var used = new HashSet<String>();
        while (matcher.find()) {
            String column = matcher.group(1);
            int i = columns.indexOf(column);
            if (i<0 || rows.getFirst().get(i).isNull()) return null;
            used.add(column);
            var value = rows.getFirst().get(i);
            String cell = displayCell(value);
            matcher.appendReplacement(filled,"");
            if (value.isNumber() && cell.startsWith("约 ")) {
                var suffix = Pattern.compile("约?[为是] *$").matcher(filled);
                if (suffix.find()) {
                    filled.setLength(suffix.start());
                    cell = "约为 "+cell.substring(2);
                }
            }
            filled.append(cell);
        }
        matcher.appendTail(filled);
        // Only substitute exact slots. Static words cannot include numeric answers or markup.
        if (used.isEmpty() || (rows.size()==1 && !used.containsAll(columns))
                || !matcher.replaceAll("").matches("[\\p{L} ，。；：、（）%]*")) return null;
        return filled.toString();
    }

    private static String displayCell(JsonNode value) {
        if (value.isFloatingPointNumber() && value.decimalValue().stripTrailingZeros().scale()>6) {
            var rounded = value.decimalValue().setScale(2,RoundingMode.HALF_UP);
            if (rounded.signum()!=0) return "约 "+rounded.stripTrailingZeros().toPlainString();
        }
        return cell(value);
    }

    private static String cell(JsonNode value) {
        if (value.isNull()) return "无数据";
        if (value.isNumber()) return value.decimalValue().stripTrailingZeros().toPlainString();
        return value.asText();
    }

    private String describe(JsonNode row) {
        var items = new StringJoiner("，");
        for (int i=0; i<columns.size(); i++)
            items.add(labels.get(columns.get(i))+"为 "+displayCell(row.get(i)));
        return items.toString();
    }

    /** A follow-up operates on one copy of the returned rows, never on all engine copies. */
    String calculate(Calculation task) {
        if (view.attention() || rows.isEmpty()) return view.text();
        List<JsonNode> selected = rows;
        if (task.filterColumn()!=null && !task.filterColumn().isBlank()) {
            int key = columns.indexOf(task.filterColumn());
            if (key<0 || task.filterValue()==null) return "请指定已有的筛选列和值。";
            selected = rows.stream().filter(r -> !r.get(key).isNull() && cell(r.get(key)).equals(task.filterValue())).toList();
        }
        if (selected.isEmpty()) return "上次结果中没有符合条件的记录。";
        String op = Objects.toString(task.operation(),"");
        if ("COUNT_ROWS".equals(op)) return "上次结果中符合条件的有 "+selected.size()+" 行。";
        if ("ROW".equals(op)) {
            int index = task.position()==null ? 1 : task.position();
            if (index<1 || index>selected.size()) return "上次结果中没有这一行。";
            return describe(selected.get(index-1))+"。";
        }
        if (task.column()==null || !columns.contains(task.column())) return "请指定要计算的列，可选 "+String.join("、",labels.values())+"。";
        int i = columns.indexOf(task.column());
        var label = labels.get(task.column());
        var values = selected.stream().filter(r -> !r.get(i).isNull()).toList();
        if (values.isEmpty() || values.stream().anyMatch(r -> !r.get(i).isNumber()))
            return label+"没有可用于本次计算的数值。";
        if ("MAX".equals(op) || "MIN".equals(op)) {
            var order = Comparator.comparing((JsonNode row) -> row.get(i).decimalValue());
            var extreme = Collections.max(values,"MAX".equals(op) ? order : order.reversed()).get(i).decimalValue();
            var ties = values.stream().filter(r -> r.get(i).decimalValue().compareTo(extreme)==0).toList();
            String detail = String.join("；",ties.stream().limit(5).map(this::describe).toList());
            return label+("MAX".equals(op) ? "最高" : "最低")+"的结果中，"+detail+"。"
                    +(ties.size()>5 ? "共 "+ties.size()+" 条并列，已列出前 5 条。" : "");
        }
        var sum = values.stream().map(r -> r.get(i).decimalValue()).reduce(BigDecimal.ZERO,BigDecimal::add);
        return switch (op) {
            case "SUM" -> "上次结果中，"+label+"逐行相加为 "+sum.stripTrailingZeros().toPlainString()+"。";
            case "AVG" -> "上次结果中，"+label+"的算术平均值为 "+sum.divide(BigDecimal.valueOf(values.size()),
                    6,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()+"。";
            default -> "请说明要对上次结果进行哪种计算。";
        };
    }
}

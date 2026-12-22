package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentCompiler.invalid;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.DecimalNode;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.*;
import java.util.regex.Pattern;

/** Per-request evidence. Only metadata(), never these rows, crosses the model boundary. */
final class AnalysisFacts {
    record Ref(int step,String column,int row) {}
    record Fact(UUID runId,String title,List<String> columns,List<JsonNode> rows,boolean ordered,String text) {}
    record Filter(AgentPlan.Input input,String marker,String literal) {}
    private final Map<Integer,Boolean> conditions=new HashMap<>();
    private final Map<Integer,Fact> facts=new LinkedHashMap<>();
    private static final Pattern SLOT=Pattern.compile("\\{(\\d)\\.([a-z][a-z0-9_]{0,47})}");

    void add(int index,String question,AgentPlan plan,AgentRepository.Run run) {
        var answer=new ResultAnswer(plan,run);
        if (answer.view().attention()) throw invalid(answer.view().text());
        var rows=answer.verifiedRows();
        facts.put(index,new Fact(run.id(),question,plan.units().getFirst().columns(),rows,
                plan.nativeSpec()!=null && plan.nativeSpec().ordered(),answer.view().text()));
    }

    List<Map<String,Object>> metadata() {
        var observations=new ArrayList<Map<String,Object>>();
        facts.forEach((index,f) -> {
            var fields=new LinkedHashMap<String,String>();
            for (int i=0;i<f.columns.size();i++) {
                var first=f.rows.isEmpty() ? null : f.rows.getFirst().get(i);
                fields.put(f.columns.get(i),first==null || first.isNull() ? "empty" : first.isNumber() ? "number" : "text");
            }
            var observation=new LinkedHashMap<String,Object>();
            observation.put("step",index);
            observation.put("task",f.title);
            observation.put("fields",fields);
            observation.put("rows",f.rows.size());
            observation.put("ordered",f.ordered);
            if (conditions.containsKey(index)) observation.put("met",conditions.get(index));
            observations.add(observation);
        });
        return observations;
    }

    private Fact source(Ref ref) {
        var f=ref==null ? null : facts.get(ref.step);
        if (f==null || ref.column==null || !f.columns.contains(ref.column)) throw invalid("引用的步骤或列不存在。");
        return f;
    }

    private JsonNode value(Ref ref) {
        var f=source(ref);
        if (ref.row<1 || ref.row>f.rows.size() || f.rows.size()>1 && !f.ordered)
            throw invalid("需要引用有序、非空结果中的有效行。");
        var v=f.rows.get(ref.row-1).get(f.columns.indexOf(ref.column));
        if (v.isNull()) throw invalid("引用的值为空。");
        return v;
    }

    String sourceTitle(Ref ref) { return source(ref).title; }

    Filter filter(Ref ref) {
        var v=value(ref);
        var input=new AgentPlan.Input(source(ref).runId,ref.column,ref.row);
        if (v.isNumber()) {
            var number=v.decimalValue().stripTrailingZeros().toPlainString();
            if (number.matches("[0-9]{1,16}(\\.[0-9]{1,10})?")) return new Filter(input,"987654",number);
        }
        if (v.isTextual() && v.asText().matches("[\\p{L}\\p{N} _.,&-]{1,100}") && !v.asText().contains("--"))
            return new Filter(input,"'DTREF'","'"+v.asText()+"'");
        throw invalid("该值不适合用作只读筛选条件，请优先选用编号、年份或短文本。");
    }

    private BigDecimal numeric(Ref ref) {
        var v=value(ref);
        if (!v.isNumber()) throw invalid("计算只能使用数值列。");
        return v.decimalValue();
    }

    boolean check(int index,String title,String op,Ref left,Ref right,BigDecimal threshold,String prompt) {
        if (right==null) {
            if (threshold==null || threshold.precision()>20 || Math.abs((long)threshold.scale())>12 ||
                    !Pattern.compile("(?<![0-9.])"+Pattern.quote(threshold.stripTrailingZeros().toPlainString())+"(?![0-9.])")
                            .matcher(prompt).find()) throw invalid("条件阈值必须来自用户原问题。");
        } else threshold=numeric(right);
        int cmp=numeric(left).compareTo(threshold);
        boolean met=switch (op) {
            case "GT" -> cmp>0;
            case "GE" -> cmp>=0;
            case "LT" -> cmp<0;
            case "LE" -> cmp<=0;
            case "EQ" -> cmp==0;
            default -> throw invalid("未识别的比较方式。");
        };
        var row=com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode().add(met ? "满足" : "不满足");
        facts.put(index,new Fact(source(left).runId,title,List.of("outcome"),List.of(row),true,title+"的条件"+row.get(0).asText()+"。"));
        conditions.put(index,met);
        return met;
    }

    void calculate(int index,String title,String op,Ref left,Ref right) {
        var f=source(left);
        BigDecimal result;
        String unit="";
        if (Set.of("SUM","AVG","MAX","MIN").contains(op)) {
            int i=f.columns.indexOf(left.column);
            var cells=f.rows.stream().map(row -> row.get(i)).filter(v -> !v.isNull()).toList();
            if (cells.isEmpty() || !cells.stream().allMatch(JsonNode::isNumber)) throw invalid("没有可计算的数值。");
            var numbers=cells.stream().map(JsonNode::decimalValue).toList();
            var sum=numbers.stream().reduce(BigDecimal.ZERO,BigDecimal::add);
            result=switch(op) {
                case "SUM" -> sum;
                case "MAX" -> Collections.max(numbers);
                case "MIN" -> Collections.min(numbers);
                default -> sum.divide(BigDecimal.valueOf(numbers.size()),MathContext.DECIMAL128);
            };
        } else {
            var a=numeric(left);
            var b=numeric(right);
            if ("DIFFERENCE".equals(op)) result=a.subtract(b);
            else {
                if (!Set.of("RATIO","PERCENT","GROWTH").contains(op)) throw invalid("暂不支持该计算。");
                if (b.signum()==0) throw invalid("分母为零，无法计算比例。");
                result=("GROWTH".equals(op) ? a.subtract(b) : a).divide(b,MathContext.DECIMAL128);
                if (!"RATIO".equals(op)) {
                    result=result.movePointRight(2);
                    unit="%";
                }
            }
        }
        var row=com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode().add(DecimalNode.valueOf(result));
        var column=unit.isEmpty() ? "value" : "percent";
        var rounded=result.setScale(unit.isEmpty()?6:2,RoundingMode.HALF_UP);
        var text=title+(rounded.compareTo(result)==0 ? "为 " : "约为 ")+rounded.stripTrailingZeros().toPlainString()+unit+"。";
        facts.put(index,new Fact(f.runId,title,List.of(column),List.of(row),true,text));
    }

    // Model supplies the wording only. Reject literals, guessed numbers, incomplete references and markup.
    String finish(String template) {
        var fallback=String.join("\n\n",facts.entrySet().stream().filter(e -> e.getKey()>0).map(e -> e.getValue().text).toList());
        if (template==null || template.length()>320 || !SLOT.matcher(template).replaceAll("").matches("[\\p{L} ，。；：、（）%《》\\n]*"))
            return fallback;
        var used=new HashSet<Integer>();
        var out=new StringBuilder();
        var matcher=SLOT.matcher(template);
        while (matcher.find()) {
            int step=Integer.parseInt(matcher.group(1));
            String col=matcher.group(2);
            var f=facts.get(step);
            if (f==null || !f.columns.contains(col) || f.rows.isEmpty() || f.rows.size()>1 && !f.ordered) return fallback;
            var cell=f.rows.getFirst().get(f.columns.indexOf(col));
            if (cell.isNull()) return fallback;
            matcher.appendReplacement(out,"");
            out.append(cell.isNumber() ? cell.decimalValue().setScale("percent".equals(col) ? 2 : 6,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() : cell.asText());
            used.add(step);
        }
        matcher.appendTail(out);
        if (used.isEmpty() || facts.keySet().stream().anyMatch(i -> i>0 && !used.contains(i))) return fallback;
        return out.toString();
    }
}

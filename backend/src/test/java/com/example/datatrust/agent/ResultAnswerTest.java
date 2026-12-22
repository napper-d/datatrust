package com.example.datatrust.agent;

import static com.example.datatrust.agent.AgentPlan.*;
import static com.example.datatrust.executor.spi.EngineType.*;
import static org.assertj.core.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.Test;

class ResultAnswerTest {
    private final ObjectMapper json = new ObjectMapper();

    private ResultAnswer result(List<String> columns, String sentence, List<?> rows, String state) {
        var display = new Display(false,Map.of("key","名称","v","分数"),sentence);
        var units = List.of(POSTGRES,HIVE).stream()
                .map(e -> new Unit(e,Step.MAIN,"",Map.of(),columns,List.of())).toList();
        var plan = new AgentPlan(null,"NATIVE","统计评分",units,null,
                new NativeSpec(List.of(),true,List.of(),Map.of(),null,List.of(),display));
        var results = units.stream().map(u -> Map.of("engine",u.engine(),"step","MAIN","columns",columns,
                "rows",rows,"source",state.equals("fixture") ? "FIXTURE" : "LIVE","truncated",state.equals("truncated"))).toList();
        var report = json.valueToTree(Map.of("results",results,"incomplete",state.equals("partial"),
                "checks",List.of(Map.of("matched",!state.equals("different"))),
                "assertions",List.of(Map.of("status",state.equals("failed") ? "FAIL" : "PASS"))));
        return new ResultAnswer(plan,new AgentRepository.Run(UUID.randomUUID(),UUID.randomUUID(),"DONE",report,null));
    }

    @Test void rendersValuesInsteadOfRowCounts() {
        for (var n : List.of(0, 32, 7.25, -1)) {
            var view=result(List.of("v"),"平均分为 {v}。",List.of(List.of(n)),"ok").view();
            assertThat(view.text()).isEqualTo("平均分为 "+n+"。");
            assertThat(view.verification()).isFalse();
        }
    }

    @Test void roundedAverageReadsNaturally() {
        var view=result(List.of("v"),"平均分为 {v}。",List.of(List.of(96.7406994047619)),"ok").view();
        assertThat(view.text()).isEqualTo("平均分约为 96.74。");
    }

    @Test void neverPublishesUnboundGuessesAndPreservesNull() {
        for (var sentence : List.of("答案是 42。","{unknown}","答案 42 {v}","{v}<script>"))
            assertThat(result(List.of("v"),sentence,List.of(List.of(0)),"ok").view().text()).isEqualTo("分数为 0。");
        assertThat(result(List.of("v"),"{v}",List.of(Collections.singletonList(null)),"ok").view().text()).contains("无数据");
        assertThat(result(List.of("v"),"{v}",List.of(),"ok").view().text()).contains("没有找到");
    }

    @Test void canFindAndCompareExistingRowsWithoutCountingEngineCopies() {
        var answer = result(List.of("key","v"),"排名首位的是{key}，得分{v}。",
                List.of(List.of("A$1",9),List.of("B",9),List.of("C",3)),"ok");
        assertThat(answer.view().text()).isEqualTo("排名首位的是A$1，得分9。");
        assertThat(answer.calculate(new ResultAnswer.Calculation("MAX","v","","",1))).contains("A$1","B").doesNotContain("C");
        assertThat(answer.calculate(new ResultAnswer.Calculation("SUM","v","","",1))).contains("21");
        assertThat(answer.calculate(new ResultAnswer.Calculation("AVG","v","","",1))).contains("7");
        assertThat(answer.calculate(new ResultAnswer.Calculation("ROW","","key","C",1))).contains("C","3");
        assertThat(answer.calculate(new ResultAnswer.Calculation("ROW","","","",2))).contains("B");
        assertThat(answer.calculate(new ResultAnswer.Calculation("COUNT_ROWS","","","",1))).contains("3 行");
    }

    @Test void incompleteOrConflictingEvidenceStopsLocalAnalysis() {
        for (String state : List.of("fixture","truncated","partial","different","failed")) {
            var answer=result(List.of("v"),"{v}",List.of(List.of(17)),state);
            assertThat(answer.view().attention()).isTrue();
            assertThat(answer.calculate(new ResultAnswer.Calculation("AVG","v","","",1))).doesNotContain("17");
        }
    }
}

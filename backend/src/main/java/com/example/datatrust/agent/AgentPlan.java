package com.example.datatrust.agent;

import com.example.datatrust.executor.spi.EngineType;
import java.util.List;
import java.util.Map;

/** Immutable executable snapshot. Native statements must pass validation before persistence and before replay. */
public record AgentPlan(Intent intent, String planner, String description, List<Unit> units, ModelUsage usage,
                        NativeSpec nativeSpec, Input input) {
    /** Locally bound query. Never send its SQL to a model or use it as a reference example. */
    public record Input(java.util.UUID runId, String column, int row) {}
    AgentPlan(Intent intent, String planner, String description, List<Unit> units, ModelUsage usage, NativeSpec nativeSpec) {
        this(intent,planner,description,units,usage,nativeSpec,null);
    }
    AgentPlan(Intent intent, String planner, String description, List<Unit> units, ModelUsage usage) {
        this(intent,planner,description,units,usage,null);
    }
    /** Presentation is optional for historical snapshots. It never influences execution or verification. */
    public record Display(boolean verification, Map<String,String> labels, String sentence) {}
    public record NativeSpec(List<String> keys, boolean ordered, List<String> tools,
                             Map<EngineType,NativeCatalog.Schema> schemas, NativeReview.Audit audit,
                             List<AgentKnowledge.Hint> references, Display display) {
        NativeSpec(List<String> keys, boolean ordered, List<String> tools,
                   Map<EngineType,NativeCatalog.Schema> schemas, NativeReview.Audit audit,
                   List<AgentKnowledge.Hint> references) {
            this(keys,ordered,tools,schemas,audit,references,null);
        }
        NativeSpec(List<String> keys, boolean ordered, List<String> tools, Map<EngineType,NativeCatalog.Schema> schemas) {
            this(keys,ordered,tools,schemas,null,List.of());
        }
    }
    public record ModelUsage(String model, long elapsedMs, Integer promptTokens, Integer completionTokens) {}
    public enum Domain { WORK, REVIEW }
    public enum Grouping { YEAR, MONTH, TOTAL, DETAIL }
    public enum Metric { COUNT, AVG, SUM }
    public enum Step { MAIN, TOTAL }

    public record Intent(Domain domain, Grouping grouping, int start, int end, String genre,
                         boolean movieOnly, String keyword, List<Metric> metrics,
                         List<EngineType> engines) {}

    public record Unit(EngineType engine, Step step, String body, Map<String,Object> params,
                       List<String> columns, List<String> dependencies) {}
}

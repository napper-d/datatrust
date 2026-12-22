package com.example.datatrust.agent;

import com.example.datatrust.executor.spi.EngineType;

@FunctionalInterface
interface AgentProgress {
    AgentProgress NONE = (type, data) -> {};
    void emit(String type, Object data);
    default void step(String label) { emit("step",label); }
    default void inspect(EngineType engine) {
        step("读取 " + switch (engine) {
            case POSTGRES -> "PostgreSQL";
            case HIVE -> "Hive";
            case NEO4J -> "Neo4j";
            default -> engine.name();
        } + " 结构");
    }
}

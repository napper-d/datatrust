package com.example.datatrust.executor.spi;

/**
 * 目标引擎类型。FIXTURE 不是真实数据库，用于回放已记录结果。
 */
public enum EngineType {
    POSTGRES,
    HIVE,
    NEO4J,
    FIXTURE
}

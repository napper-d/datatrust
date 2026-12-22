package com.example.datatrust.executor.spi;

/**
 * 查询执行器 SPI。
 *
 * <p>实现方：{@code executor.postgres}（M2）、{@code executor.hive}（M3）、
 * {@code executor.neo4j}（M4）、{@code executor.fixture}（M3）。
 *
 * <p>实现约束：
 * <ul>
 *   <li>只读：不得执行 DDL/DML；连接层需设置 read-only。</li>
 *   <li>必须有超时与最大行数保护。</li>
 *   <li>不得吞掉数据库异常；统一包装为 {@link QueryExecutionException}。</li>
 * </ul>
 */
public interface QueryExecutor {

    EngineType engineType();

    /** Parse and plan an already validated native statement, without reading result rows. */
    default void explain(QueryRequest request) {
        throw new UnsupportedOperationException("引擎不支持预检。");
    }

    QueryResult execute(QueryRequest request);
}

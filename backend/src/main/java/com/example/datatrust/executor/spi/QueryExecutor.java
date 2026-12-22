package com.example.datatrust.executor.spi;

/**
 * 查询执行器 SPI。
 *
 * <p>实现方：{@code executor.jdbc}（通用 JDBC，type=JDBC）、{@code executor.hive}（type=HIVE）、
 * {@code executor.neo4j}（type=NEO4J）、{@code executor.fixture}（type=FIXTURE）。
 *
 * <p>引擎类型与查询语言都是字符串，不再使用固定枚举：{@code engine_profile.type} 决定路由到哪个执行器，
 * {@code engine_profile.language} 决定查询语言。新增一种数据库类型只需要增加一个实现类并声明 Bean，
 * 不需要修改平台代码或 {@code engine.yaml} 的校验白名单。
 *
 * <p>实现约束：
 * <ul>
 *   <li>只读：不得执行 DDL/DML；连接层需设置 read-only。</li>
 *   <li>必须有超时与最大行数保护。</li>
 *   <li>不得吞掉数据库异常；统一包装为 {@link QueryExecutionException}。</li>
 * </ul>
 */
public interface QueryExecutor {

    /** 该执行器支持的引擎类型（大写字符串，与 {@code engine_profile.type} 对应），例如 {@code JDBC}。 */
    String engineType();

    QueryResult execute(QueryRequest request);
}

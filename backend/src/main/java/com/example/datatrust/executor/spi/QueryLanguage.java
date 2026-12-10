package com.example.datatrust.executor.spi;

/**
 * 查询语言。SQL 覆盖 PostgreSQL / Hive，CYPHER 覆盖 Neo4j。
 */
public enum QueryLanguage {
    SQL,
    CYPHER
}

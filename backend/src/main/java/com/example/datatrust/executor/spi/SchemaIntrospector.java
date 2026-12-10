package com.example.datatrust.executor.spi;

import java.util.List;

/**
 * 引擎结构自省 SPI。各引擎 owner 实现自己的表/字段/主键读取。
 */
public interface SchemaIntrospector {

    EngineType engineType();

    List<TableSchema> introspect();
}

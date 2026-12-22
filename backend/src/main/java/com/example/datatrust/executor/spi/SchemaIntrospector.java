package com.example.datatrust.executor.spi;

import java.util.List;

/**
 * 引擎结构自省 SPI。各引擎 owner 实现自己的表/字段/主键读取。
 */
public interface SchemaIntrospector {

    /** 该自省器对应的引擎类型（大写字符串，与 {@code engine_profile.type} 对应）。 */
    String engineType();

    List<TableSchema> introspect();
}

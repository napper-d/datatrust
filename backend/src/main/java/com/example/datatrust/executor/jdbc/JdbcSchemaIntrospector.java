package com.example.datatrust.executor.jdbc;

import com.example.datatrust.executor.spi.ColumnSchema;
import com.example.datatrust.executor.spi.SchemaIntrospector;
import com.example.datatrust.executor.spi.TableSchema;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.TreeMap;

/**
 * 通用 JDBC 结构自省（PostgreSQL 元数据查询）。
 *
 * <p>只按引擎名读取对应 {@code engine_profile} 的连接；不是 Spring Bean，调用方显式传入
 * 要自省的引擎名。
 */
public final class JdbcSchemaIntrospector implements SchemaIntrospector {

    private static final String SCHEMA = """
            SELECT c.relname, a.attname, pg_catalog.format_type(a.atttypid, a.atttypmod) AS type_name,
                   NOT a.attnotnull AS nullable, array_position(pk.conkey, a.attnum) AS pk_position
            FROM pg_catalog.pg_class c
            JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
            JOIN pg_catalog.pg_attribute a ON a.attrelid = c.oid
            LEFT JOIN pg_catalog.pg_constraint pk ON pk.conrelid = c.oid AND pk.contype = 'p'
            WHERE n.nspname = current_schema() AND c.relkind IN ('r','p')
              AND a.attnum > 0 AND NOT a.attisdropped
              AND has_table_privilege(c.oid, 'SELECT')
            ORDER BY c.relname, a.attnum
            """;

    private final JdbcConnections connections;
    private final String engineName;

    public JdbcSchemaIntrospector(JdbcConnections connections, String engineName) {
        this.connections = connections;
        this.engineName = engineName;
    }

    @Override
    public String engineType() {
        return "JDBC";
    }

    @Override
    public List<TableSchema> introspect() {
        return connections.read(engineName, "schema", 0, connection -> {
            var columns = new LinkedHashMap<String, List<ColumnSchema>>();
            var primaryKeys = new LinkedHashMap<String, TreeMap<Integer, String>>();
            try (var statement = connection.prepareStatement(SCHEMA); var result = statement.executeQuery()) {
                while (result.next()) {
                    String table = result.getString("relname");
                    String name = result.getString("attname");
                    columns.computeIfAbsent(table, ignored -> new ArrayList<>())
                            .add(new ColumnSchema(name, result.getString("type_name"), result.getBoolean("nullable")));
                    var key = primaryKeys.computeIfAbsent(table, ignored -> new TreeMap<>());
                    Integer index = result.getObject("pk_position", Integer.class);
                    if (index != null) {
                        key.put(index, name);
                    }
                }
            }
            return columns.entrySet().stream()
                    .map(entry -> new TableSchema(entry.getKey(), entry.getValue(),
                            List.copyOf(primaryKeys.get(entry.getKey()).values())))
                    .toList();
        });
    }
}

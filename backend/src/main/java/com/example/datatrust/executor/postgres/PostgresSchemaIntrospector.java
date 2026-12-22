package com.example.datatrust.executor.postgres;

import com.example.datatrust.executor.spi.ColumnSchema;
import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.executor.spi.SchemaIntrospector;
import com.example.datatrust.executor.spi.TableSchema;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.TreeMap;
import org.springframework.stereotype.Component;

/** 一次读取当前 schema 的普通表和分区表，保留字段顺序和复合主键的声明顺序。 */
@Component
public final class PostgresSchemaIntrospector implements SchemaIntrospector {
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

    private final PostgresConnections connections;

    PostgresSchemaIntrospector(PostgresConnections connections) {
        this.connections = connections;
    }

    /** Single-column, validated foreign keys only. Composite keys need a joint predicate. */
    public List<String> foreignKeys() {
        return connections.read("foreign-keys", 10000, connection -> {
            var edges = new ArrayList<String>();
            try (var query = connection.prepareStatement("""
                    SELECT t.relname, a.attname, r.relname, b.attname
                    FROM pg_catalog.pg_constraint k
                    JOIN pg_catalog.pg_class t ON t.oid=k.conrelid
                    JOIN pg_catalog.pg_class r ON r.oid=k.confrelid
                    JOIN pg_catalog.pg_attribute a ON a.attrelid=t.oid AND a.attnum=k.conkey[1]
                    JOIN pg_catalog.pg_attribute b ON b.attrelid=r.oid AND b.attnum=k.confkey[1]
                    WHERE k.contype='f' AND k.convalidated AND cardinality(k.conkey)=1
                      AND t.relnamespace='public'::regnamespace AND r.relnamespace=t.relnamespace
                    ORDER BY 1,2
                    """); var rows = query.executeQuery()) {
                while (rows.next()) edges.add(rows.getString(1)+"."+rows.getString(2)+"="
                        +rows.getString(3)+"."+rows.getString(4));
            }
            return List.copyOf(edges);
        });
    }

    @Override
    public EngineType engineType() {
        return EngineType.POSTGRES;
    }

    @Override
    public List<TableSchema> introspect() {
        return connections.read("schema", 0, connection -> {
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

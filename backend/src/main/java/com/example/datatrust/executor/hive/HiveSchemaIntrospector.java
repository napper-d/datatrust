package com.example.datatrust.executor.hive;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.spi.ColumnSchema;
import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.example.datatrust.executor.spi.SchemaIntrospector;
import com.example.datatrust.executor.spi.TableSchema;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Hive / Spark 结构自省：列出 {@code movie_dw} 下的表、字段与类型。
 *
 * <p>走 JDBC {@link DatabaseMetaData} 的 getTables / getColumns；Hive 没有主键元数据，
 * primaryKey 返回空列表（与 Hive 外部表的事实一致，不猜主键）。
 */
@Component
public class HiveSchemaIntrospector implements SchemaIntrospector {

    private static final String DATABASE = "movie_dw";

    private final EngineProfileRepository engines;
    private final ObjectMapper json;
    private final ExecutorProperties defaults;

    public HiveSchemaIntrospector(EngineProfileRepository engines, ObjectMapper json, ExecutorProperties defaults) {
        this.engines = engines;
        this.json = json;
        this.defaults = defaults;
    }

    @Override
    public EngineType engineType() {
        return EngineType.HIVE;
    }

    @Override
    public List<TableSchema> introspect() {
        EngineProfile profile = engines.findByName(HiveQueryExecutor.ENGINE_NAME).orElseThrow(() ->
                new QueryExecutionException("schema", EngineType.HIVE, "引擎 hive 尚未注册", null));
        HiveQueryExecutor.Settings settings = HiveQueryExecutor.Settings.load(profile, json, defaults, null);
        List<TableSchema> tables = new ArrayList<>();
        try (Connection connection = HiveQueryExecutor.openJdbc(settings);
             ResultSet tableRows = connection.getMetaData()
                     .getTables(null, DATABASE, "%", new String[] {"TABLE"})) {
            while (tableRows.next()) {
                String tableName = tableRows.getString("TABLE_NAME");
                tables.add(new TableSchema(tableName, columns(connection, tableName), List.of()));
            }
            return List.copyOf(tables);
        } catch (SQLException ex) {
            throw new QueryExecutionException("schema", EngineType.HIVE,
                    "Hive 结构自省失败：" + ex.getMessage(), ex);
        }
    }

    private static List<ColumnSchema> columns(Connection connection, String tableName) throws SQLException {
        List<ColumnSchema> columns = new ArrayList<>();
        try (ResultSet rows = connection.getMetaData().getColumns(null, DATABASE, tableName, "%")) {
            while (rows.next()) {
                String name = rows.getString("COLUMN_NAME");
                String type = rows.getString("TYPE_NAME");
                boolean nullable = rows.getInt("NULLABLE") != DatabaseMetaData.columnNoNulls;
                columns.add(new ColumnSchema(name, type, nullable));
            }
        }
        return List.copyOf(columns);
    }
}

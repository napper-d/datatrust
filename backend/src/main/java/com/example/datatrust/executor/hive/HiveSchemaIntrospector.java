package com.example.datatrust.executor.hive;

import com.example.datatrust.catalog.EngineProfile;
import com.example.datatrust.catalog.EngineProfileRepository;
import com.example.datatrust.config.EnvPlaceholders;
import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.spi.ColumnSchema;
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
import java.util.Locale;

/**
 * Hive / Spark 结构自省：列出指定引擎配置中 {@code dataset} 库下的表、字段与类型。
 *
 * <p>走 JDBC {@link DatabaseMetaData} 的 getTables / getColumns；Hive 没有主键元数据，
 * primaryKey 返回空列表（与 Hive 外部表的事实一致，不猜主键）。
 */
public final class HiveSchemaIntrospector implements SchemaIntrospector {

    private final EngineProfileRepository engines;
    private final ObjectMapper json;
    private final ExecutorProperties defaults;
    private final EnvPlaceholders placeholders;
    private final String engineName;

    public HiveSchemaIntrospector(
            EngineProfileRepository engines,
            ObjectMapper json,
            ExecutorProperties defaults,
            EnvPlaceholders placeholders,
            String engineName) {
        this.engines = engines;
        this.json = json;
        this.defaults = defaults;
        this.placeholders = placeholders;
        this.engineName = engineName == null ? "hive" : engineName.trim().toLowerCase(Locale.ROOT);
    }

    @Override
    public String engineType() {
        return "HIVE";
    }

    @Override
    public List<TableSchema> introspect() {
        EngineProfile profile = engines.findByName(engineName)
                .filter(EngineProfile::isEnabled)
                .orElseThrow(() -> new QueryExecutionException("schema", engineName,
                        "引擎 " + engineName + " 尚未注册", null));
        HiveQueryExecutor.Settings settings =
                HiveQueryExecutor.Settings.load(profile, json, defaults, null, placeholders);
        String database = settings.dataset();
        if (database.isBlank()) {
            throw new QueryExecutionException("schema", engineName,
                    "引擎 " + engineName + " 的配置缺少 dataset", null);
        }
        List<TableSchema> tables = new ArrayList<>();
        try (Connection connection = HiveQueryExecutor.openJdbc(settings);
             ResultSet tableRows = connection.getMetaData()
                     .getTables(null, database, "%", new String[] {"TABLE"})) {
            while (tableRows.next()) {
                String tableName = tableRows.getString("TABLE_NAME");
                tables.add(new TableSchema(tableName, columns(connection, database, tableName), List.of()));
            }
            return List.copyOf(tables);
        } catch (SQLException ex) {
            throw new QueryExecutionException("schema", engineName,
                    "Hive 结构自省失败：" + ex.getMessage(), ex);
        }
    }

    private static List<ColumnSchema> columns(Connection connection, String database, String tableName)
            throws SQLException {
        List<ColumnSchema> columns = new ArrayList<>();
        try (ResultSet rows = connection.getMetaData().getColumns(null, database, tableName, "%")) {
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

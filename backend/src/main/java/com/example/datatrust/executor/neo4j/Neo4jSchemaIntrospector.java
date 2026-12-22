package com.example.datatrust.executor.neo4j;

import com.example.datatrust.config.ExecutorProperties;
import com.example.datatrust.executor.spi.ColumnSchema;
import com.example.datatrust.executor.spi.SchemaIntrospector;
import com.example.datatrust.executor.spi.TableSchema;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import org.neo4j.driver.Driver;
import org.neo4j.driver.SessionConfig;
import org.neo4j.driver.TransactionConfig;
import org.neo4j.driver.Value;

/** Neo4j 结构自省：按引擎名从 {@code engine_profile} 取连接。 */
public final class Neo4jSchemaIntrospector implements SchemaIntrospector {
    private final Neo4jConnections connections;
    private final ExecutorProperties defaults;
    private final String engineName;

    public Neo4jSchemaIntrospector(Neo4jConnections connections, ExecutorProperties defaults, String engineName) {
        this.connections = connections;
        this.defaults = defaults;
        this.engineName = engineName == null ? "neo4j" : engineName.trim().toLowerCase();
    }

    @Override
    public String engineType() {
        return "NEO4J";
    }

    @Override
    public List<TableSchema> introspect() {
        var timeout = Duration.ofMillis(defaults.defaultTimeoutMs());
        try {
            Driver driver = connections.driver(engineName);
            try (var session = driver.session(SessionConfig.defaultConfig())) {
                return session.executeRead(tx -> {
                    var columns = new TreeMap<String, List<ColumnSchema>>();
                    var result = tx.run("""
                            CALL db.schema.nodeTypeProperties()
                            YIELD nodeLabels, propertyName, propertyTypes, mandatory
                            UNWIND nodeLabels AS label
                            RETURN 'node:' + label AS name, propertyName, propertyTypes, mandatory
                            UNION
                            CALL db.schema.relTypeProperties()
                            YIELD relType, propertyName, propertyTypes, mandatory
                            RETURN 'rel:' + replace(substring(relType, 1), '`', '') AS name,
                                   propertyName, propertyTypes, mandatory
                            """);
                    while (result.hasNext()) {
                        var row = result.next();
                        var fields = columns.computeIfAbsent(row.get("name").asString(), ignored -> new ArrayList<>());
                        if (!row.get("propertyName").isNull()) {
                            var types = row.get("propertyTypes").asList(Value::asString).stream().sorted().toList();
                            fields.add(new ColumnSchema(row.get("propertyName").asString(),
                                    String.join("|", types), !row.get("mandatory").asBoolean(false)));
                        }
                    }
                    return columns.entrySet().stream().map(entry -> new TableSchema(entry.getKey(),
                            entry.getValue().stream().sorted(java.util.Comparator.comparing(ColumnSchema::name)).toList(),
                            List.of())).toList();
                }, TransactionConfig.builder().withTimeout(timeout).build());
            }
        } catch (RuntimeException ex) {
            throw Neo4jQueryExecutor.failure("schema", engineName, ex);
        }
    }
}

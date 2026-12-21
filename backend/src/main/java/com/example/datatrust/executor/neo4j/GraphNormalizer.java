package com.example.datatrust.executor.neo4j;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.time.temporal.TemporalAccessor;
import java.time.temporal.TemporalAmount;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.neo4j.driver.types.Node;
import org.neo4j.driver.types.Path;
import org.neo4j.driver.types.Point;
import org.neo4j.driver.types.Relationship;

/** Convert structured cells to canonical compact JSON, preserving list and path order. */
final class GraphNormalizer {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);

    private GraphNormalizer() {}

    static Object cell(Object raw) {
        Object value = normalize(raw);
        if (!(value instanceof Map || value instanceof List)) return value;
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Cannot serialize graph value", ex);
        }
    }

    private static Object normalize(Object value) {
        if (value instanceof Node node) {
            var labels = new ArrayList<String>();
            node.labels().forEach(labels::add);
            labels.sort(String::compareTo);
            return Map.of("labels", labels, "properties", normalize(node.asMap()));
        }
        if (value instanceof Relationship edge) {
            return Map.of("type", edge.type(), "properties", normalize(edge.asMap()));
        }
        if (value instanceof Path path) {
            var steps = new ArrayList<>();
            steps.add(normalize(path.start()));
            for (var step : path) {
                boolean forward = step.start().elementId().equals(step.relationship().startNodeElementId());
                steps.add(Map.of("forward", forward, "relationship", normalize(step.relationship())));
                steps.add(normalize(step.end()));
            }
            return steps;
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> sorted = new TreeMap<>();
            map.forEach((key, item) -> sorted.put(key.toString(), normalize(item)));
            return sorted;
        }
        if (value instanceof List<?> list) return list.stream().map(GraphNormalizer::normalize).toList();
        if (value instanceof TemporalAccessor || value instanceof TemporalAmount || value instanceof Point) {
            return value.toString();
        }
        if (value instanceof byte[] bytes) return java.util.Base64.getEncoder().encodeToString(bytes);
        return value;
    }
}

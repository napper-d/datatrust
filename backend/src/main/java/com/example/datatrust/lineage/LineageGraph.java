package com.example.datatrust.lineage;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** One request's directed graph. Insertion order determines BFS and export order. */
final class LineageGraph {
    private final Map<String, LineageNodeView> nodes = new LinkedHashMap<>();
    private final Map<String, Set<LineageEdgeView>> outgoing = new LinkedHashMap<>();

    String node(LineageNodeKind kind, String name, String label, Map<String, Object> metadata) {
        String type = kind.name().toLowerCase(Locale.ROOT);
        String key = type + ":" + name;
        nodes.putIfAbsent(key, new LineageNodeView(key, type, label, metadata));
        return key;
    }

    boolean contains(String key) {
        return nodes.containsKey(key);
    }

    void link(String from, LineageEdgeKind kind, String to) {
        if (!nodes.containsKey(from) || !nodes.containsKey(to)) {
            throw new IllegalArgumentException("Unknown lineage endpoint");
        }
        outgoing.computeIfAbsent(from, ignored -> new LinkedHashSet<>())
                .add(new LineageEdgeView(from, to, kind.name()));
    }

    ImpactResult impact(String root, int maxDepth) {
        if (!nodes.containsKey(root)) {
            return new ImpactResult(root, List.of(), List.of(), false);
        }
        int limit = maxDepth < 0 ? 6 : maxDepth;
        Map<String, Integer> depths = new LinkedHashMap<>();
        var queue = new ArrayDeque<String>();
        var edges = new LinkedHashSet<LineageEdgeView>();
        depths.put(root, 0);
        queue.add(root);
        boolean truncated = false;
        while (!queue.isEmpty()) {
            String from = queue.remove();
            int depth = depths.get(from);
            for (var edge : outgoing.getOrDefault(from, Set.of())) {
                if (!depths.containsKey(edge.to())) {
                    if (depth == limit) {
                        truncated = true;
                        continue;
                    }
                    depths.put(edge.to(), depth + 1);
                    queue.add(edge.to());
                }
                edges.add(edge);
            }
        }
        depths.remove(root);
        return new ImpactResult(root, depths.keySet().stream().map(nodes::get).toList(),
                List.copyOf(edges), truncated);
    }

    String mermaid() {
        var text = new StringBuilder("flowchart LR\n");
        Map<String, String> ids = new LinkedHashMap<>();
        for (var node : nodes.values()) {
            String id = "n" + ids.size();
            ids.put(node.key(), id);
            text.append("  ").append(id).append("[\"").append(node.kind()).append(": ")
                    .append(escape(node.label())).append("\"]\n");
        }
        outgoing.values().forEach(edges -> edges.forEach(edge ->
                text.append("  ").append(ids.get(edge.from())).append(" -->|").append(edge.kind())
                        .append("| ").append(ids.get(edge.to())).append('\n')));
        return text.toString();
    }

    private static String escape(String label) {
        return label.replace("#", "#35;").replace("&", "#38;").replace("\"", "#quot;")
                .replace("<", "#60;").replace(">", "#62;").replaceAll("\\R", " ");
    }
}

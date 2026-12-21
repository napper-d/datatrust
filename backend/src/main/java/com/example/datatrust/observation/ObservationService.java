package com.example.datatrust.observation;

import com.example.datatrust.web.dto.ObservationImportResult;
import com.example.datatrust.web.dto.ObservationView;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * M3 的性能观测：导入 bench 的 {@code summary.csv}，按 run / engine / case 查询。
 *
 * <p>{@code observation} 表只有一个 {@code metrics} JSON 列；这里把 CSV 的列规范化进 JSON
 * （engine、caseId、medianMs、minMs、maxMs、rows、status），**不改表结构**。
 * 不重新实现 bench 的 runner/预热/中位数；只做导入与对比视图。
 *
 * <p>CSV 表头（行级解析，不依赖 CSV 库）：
 * {@code engine,query_id,median_ms,min_ms,max_ms,rows,status}；
 * 至少需要 engine 与 query_id 两列，其余数值列可缺省。
 */
@Service
public class ObservationService {

    private final ObservationRepository observations;
    private final ObjectMapper json;

    public ObservationService(ObservationRepository observations, ObjectMapper json) {
        this.observations = observations;
        this.json = json;
    }

    @Transactional
    public ObservationImportResult importSummaryCsv(String csv, String source, Long runId) {
        if (csv == null || csv.isBlank()) {
            throw new IllegalArgumentException("summary.csv 内容为空");
        }
        String normalized = csv.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = normalized.split("\n", -1);
        int headerIndex = 0;
        while (headerIndex < lines.length && lines[headerIndex].isBlank()) {
            headerIndex++;
        }
        if (headerIndex >= lines.length) {
            throw new IllegalArgumentException("summary.csv 没有表头");
        }
        List<String> header = splitCsvLine(lines[headerIndex]).stream()
                .map(cell -> cell.trim().toLowerCase(Locale.ROOT))
                .toList();
        int engineCol = column(header, "engine");
        int queryCol = column(header, "query_id", "queryid", "caseid", "case_id");
        if (engineCol < 0 || queryCol < 0) {
            throw new IllegalArgumentException("summary.csv 至少需要 engine 与 query_id 两列");
        }
        int medianCol = column(header, "median_ms", "medianms");
        int minCol = column(header, "min_ms", "minms");
        int maxCol = column(header, "max_ms", "maxms");
        int rowsCol = column(header, "rows");
        int statusCol = column(header, "status");

        String effectiveSource = source == null || source.isBlank() ? "summary.csv" : source.trim();
        int imported = 0;
        for (int i = headerIndex + 1; i < lines.length; i++) {
            if (lines[i].isBlank()) {
                continue;
            }
            List<String> cells = splitCsvLine(lines[i]);
            if (cells.size() != header.size()) {
                throw new IllegalArgumentException("summary.csv 第 " + (i + 1) + " 行列数 "
                        + cells.size() + " 与表头 " + header.size() + " 不一致");
            }
            String engine = cell(cells, engineCol);
            String caseId = cell(cells, queryCol);
            if (engine.isEmpty() || caseId.isEmpty()) {
                throw new IllegalArgumentException("summary.csv 第 " + (i + 1) + " 行缺少 engine 或 query_id");
            }
            Map<String, Object> metrics = new LinkedHashMap<>();
            metrics.put("engine", engine);
            metrics.put("caseId", caseId);
            putNumber(metrics, "medianMs", cells, medianCol);
            putNumber(metrics, "minMs", cells, minCol);
            putNumber(metrics, "maxMs", cells, maxCol);
            putRows(metrics, cells, rowsCol);
            String status = cell(cells, statusCol);
            if (!status.isEmpty()) {
                metrics.put("status", status);
            }

            Observation observation = new Observation();
            observation.setRunId(runId);
            observation.setSource(effectiveSource);
            try {
                observation.setMetrics(json.writeValueAsString(metrics));
            } catch (JsonProcessingException ex) {
                throw new IllegalStateException("性能观测 metrics 序列化失败", ex);
            }
            observations.save(observation);
            imported++;
        }
        return new ObservationImportResult(imported, effectiveSource, runId);
    }

    @Transactional(readOnly = true)
    public List<ObservationView> compare(Long runId, String engine, String caseId) {
        List<Observation> rows = runId == null
                ? observations.findAll(Sort.by(Sort.Direction.DESC, "createdAt"))
                : observations.findByRunId(runId);
        List<ObservationView> views = new ArrayList<>();
        for (Observation row : rows) {
            JsonNode metrics = readMetrics(row);
            if (engine != null && !engine.isBlank()
                    && !engine.trim().equalsIgnoreCase(metrics.path("engine").asText(""))) {
                continue;
            }
            if (caseId != null && !caseId.isBlank()
                    && !caseId.trim().equalsIgnoreCase(metrics.path("caseId").asText(""))) {
                continue;
            }
            views.add(new ObservationView(
                    row.getId(), row.getRunId(), row.getSource(), metrics, row.getCreatedAt()));
        }
        return List.copyOf(views);
    }

    private JsonNode readMetrics(Observation row) {
        try {
            return json.readTree(row.getMetrics());
        } catch (JsonProcessingException ex) {
            return json.nullNode();
        }
    }

    private static int column(List<String> header, String... names) {
        for (int i = 0; i < header.size(); i++) {
            for (String name : names) {
                if (header.get(i).equals(name)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static String cell(List<String> cells, int column) {
        if (column < 0 || column >= cells.size()) {
            return "";
        }
        String value = cells.get(column);
        return value == null ? "" : value.trim();
    }

    private static void putNumber(Map<String, Object> metrics, String key, List<String> cells, int column) {
        String text = cell(cells, column);
        if (text.isEmpty()) {
            return;
        }
        try {
            metrics.put(key, Double.parseDouble(text));
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("summary.csv 的 " + key + " 不是数字：" + text);
        }
    }

    private static void putRows(Map<String, Object> metrics, List<String> cells, int column) {
        String text = cell(cells, column);
        if (text.isEmpty()) {
            return;
        }
        try {
            metrics.put("rows", Integer.parseInt(text));
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("summary.csv 的 rows 不是整数：" + text);
        }
    }

    /** 最小 CSV 行解析：支持双引号包裹与 "" 转义；bench 的 summary.csv 没有逗号字段。 */
    static List<String> splitCsvLine(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    quoted = !quoted;
                }
            } else if (c == ',' && !quoted) {
                cells.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        cells.add(current.toString());
        return cells;
    }
}

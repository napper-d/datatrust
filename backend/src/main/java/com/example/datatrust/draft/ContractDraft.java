package com.example.datatrust.draft;

import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** A portable review artifact. No filesystem writes, execution records or baseline generation. */
final class ContractDraft {
    record Candidate(String title, List<String> columns, List<String> keys, Map<String,String> queries) {}

    static ApiException invalid(String message) {
        return new ApiException(ErrorCode.INVALID_REQUEST, message);
    }

    static byte[] export(Candidate draft, Set<String> tables, ObjectMapper json) throws IOException {
        String id = "A" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
        var implementations = new StringBuilder();
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            for (var unit : draft.queries().entrySet()) {
                String engine = unit.getKey();
                boolean cypher = engine.equals("neo4j");
                String file = "queries/" + engine + "/" + id + (cypher ? ".cypher" : ".sql");
                put(zip, file, unit.getValue().strip());
                implementations.append("        - { engine: ").append(engine)
                        .append(", language: ").append(cypher ? "CYPHER" : "SQL")
                        .append(", file: ").append(file).append(" }\n");
            }
            String golden = "golden/" + id + ".json";
            String yaml = """
                    # 草稿。仅将 cases 下的用例追加到目标套件，保留目标套件的元数据。
                    suite:
                      cases:
                        - queryId: %s
                          title: %s
                          tier: coverage
                          severity: HIGH
                          params: {}
                          tables: %s
                          output: %s
                          key: %s
                          golden: %s
                          implementations:
                    """.formatted(id, json.writeValueAsString(draft.title()), json.writeValueAsString(tables),
                            json.writeValueAsString(draft.columns()), json.writeValueAsString(draft.keys()), golden);
            put(zip, "suite.yaml", yaml + implementations);
            put(zip, "README.md", """
                    # DataTrust 用例草稿 %s

                    已做只读检查与 EXPLAIN，未执行、未导入。请人工核对统计口径、比较键、排序、LIMIT 和表依赖。
                    仅有图查询时，tables 使用标签和关系名，请核对血缘映射。
                    将 queries 内的文件复制到 movie-dw，追加 suite.cases 中的用例，切勿覆盖原 suite.yaml。
                    由可信独立来源准备 %s，禁止使用本次查询结果作为 Golden。
                    运行 python scripts/check_pack.py movie-dw，审核通过后再手动导入。
                    """.formatted(id, golden));
        }
        return bytes.toByteArray();
    }

    private static void put(ZipOutputStream out, String name, String content) throws IOException {
        out.putNextEntry(new ZipEntry(name));
        out.write(content.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
    }
}

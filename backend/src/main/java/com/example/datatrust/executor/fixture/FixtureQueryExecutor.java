package com.example.datatrust.executor.fixture;

import com.example.datatrust.config.PackLocator;
import com.example.datatrust.executor.spi.EngineType;
import com.example.datatrust.executor.spi.EvidenceSource;
import com.example.datatrust.executor.spi.QueryExecutionException;
import com.example.datatrust.executor.spi.QueryExecutor;
import com.example.datatrust.executor.spi.QueryRequest;
import com.example.datatrust.executor.spi.QueryResult;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * M3 的 recorded fixture 回放执行器。
 *
 * <p>只读 {@code packs/<id>/fixtures/recorded/{caseId}-{engine}.json}，返回的
 * {@link QueryResult#evidenceSource()} 固定是 {@link EvidenceSource#RECORDED}。
 * 文件不存在抛 {@link FixtureMissingException}（由 CaseRunner 记为 SKIPPED）；
 * 文件损坏、来源不是 recorded、或 queryHash 与当前 SQL 不一致，说明 fixture 不能当
 * 本次查询的证据，抛普通 {@link QueryExecutionException}（记为 ERROR）。
 *
 * <p>为什么校验 queryHash：fixture 是“那次 SQL 在那台引擎上的真实结果”的快照。
 * SQL 改了而 fixture 没重录，拿旧结果比较会得出错误结论，必须让这条证据失效。
 */
@Component
public class FixtureQueryExecutor implements QueryExecutor {

    private final PackLocator packs;
    private final ObjectMapper json;

    public FixtureQueryExecutor(PackLocator packs, ObjectMapper json) {
        this.packs = packs;
        this.json = json;
    }

    @Override
    public EngineType engineType() {
        return EngineType.FIXTURE;
    }

    @Override
    public QueryResult execute(QueryRequest request) {
        String engine = request.engine().name().toLowerCase(Locale.ROOT);
        Path file = fixtureFile(request.caseId(), engine);
        if (!Files.isRegularFile(file)) {
            throw new FixtureMissingException(request.caseId(), request.engine(),
                    "没有该用例的 recorded fixture：" + request.caseId() + "-" + engine + ".json");
        }

        Fixture fixture;
        try {
            fixture = json.readValue(file.toFile(), Fixture.class);
        } catch (IOException ex) {
            throw new QueryExecutionException(request.caseId(), request.engine(),
                    "解析 recorded fixture 失败：" + file.getFileName(), ex);
        }
        if (fixture == null) {
            throw bad(request, "recorded fixture 为空文件");
        }
        if (fixture.source() == null || !"recorded".equalsIgnoreCase(fixture.source())) {
            throw bad(request, "fixture.source 必须是 recorded，实际是 " + fixture.source());
        }
        if (isBlank(fixture.recordedAt()) || isBlank(fixture.engineVersion()) || isBlank(fixture.queryHash())) {
            throw bad(request, "recorded fixture 缺少 recordedAt / engineVersion / queryHash 元数据");
        }
        if (fixture.caseId() != null && !fixture.caseId().equalsIgnoreCase(request.caseId())) {
            throw bad(request, "fixture.caseId=" + fixture.caseId() + " 与请求的 " + request.caseId() + " 不一致");
        }
        if (fixture.engine() != null && !fixture.engine().equalsIgnoreCase(engine)) {
            throw bad(request, "fixture.engine=" + fixture.engine() + " 与请求的 " + engine + " 不一致");
        }
        if (fixture.columns() == null || fixture.columns().isEmpty() || fixture.rows() == null) {
            throw bad(request, "recorded fixture 缺少 columns / rows");
        }
        for (List<Object> row : fixture.rows()) {
            if (row == null || row.size() != fixture.columns().size()) {
                throw bad(request, "recorded fixture 的 rows 与 columns 列数不一致");
            }
        }
        String expectedHash = "sha256:" + sha256(normalizeSql(request.body()));
        if (!expectedHash.equalsIgnoreCase(fixture.queryHash().trim())) {
            throw bad(request, "recorded fixture 与当前 SQL 不匹配（queryHash 过期），请重录："
                    + fixture.queryHash() + " != " + expectedHash);
        }

        return new QueryResult(
                fixture.columns(),
                fixture.rows(),
                fixture.elapsedMs() == null ? 0L : fixture.elapsedMs(),
                Boolean.TRUE.equals(fixture.truncated()),
                EvidenceSource.RECORDED);
    }

    /**
     * 回放文件路径。当前契约只有一个 pack 时自动选它；多 pack 的情况必须由调用方
     * 显式区分，这里不猜。
     */
    private Path fixtureFile(String caseId, String engine) {
        String packId = packs.resolvePackId(null);
        Path packDir = packs.packDir(packId);
        String safeCase = caseId == null ? "" : caseId.trim();
        if (safeCase.isEmpty() || safeCase.contains("/") || safeCase.contains("\\") || safeCase.contains("..")) {
            throw new IllegalArgumentException("非法 caseId：" + caseId);
        }
        return packDir.resolve("fixtures").resolve("recorded").resolve(safeCase + "-" + engine + ".json");
    }

    private static QueryExecutionException bad(QueryRequest request, String message) {
        return new QueryExecutionException(request.caseId(), request.engine(), message, null);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** fixture 的 queryHash 口径：SQL 文本统一 CRLF→LF 后做 SHA-256，前缀 sha256:。 */
    public static String queryHash(String sql) {
        return "sha256:" + sha256(normalizeSql(sql));
    }

    private static String normalizeSql(String sql) {
        return sql == null ? "" : sql.replace("\r\n", "\n").replace('\r', '\n');
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Fixture(
            String caseId,
            String engine,
            List<String> columns,
            List<List<Object>> rows,
            Long elapsedMs,
            Boolean truncated,
            String source,
            String recordedAt,
            String engineVersion,
            String queryHash,
            String recordedBy) {
    }
}

package com.example.datatrust.catalog;

import com.example.datatrust.config.PackLocator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动时把 {@code packs/{packId}/engines/*.yaml} 注册进 {@code engine_profile}。
 *
 * <p>Pack 是引擎配置的唯一来源：这里只 upsert，不删除、不改密码。密码永远留在环境变量里，
 * 数据库只保存占位符（例如 {@code ${POSTGRES_PASSWORD}}），避免凭据落库。
 *
 * <p>幂等：同一引擎名重复启动只更新元信息，不新增行，{@code test_result.engine_profile_id}
 * 因此保持稳定。
 */
@Component
public class EngineRegistry implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(EngineRegistry.class);
    private static final String SUITE_FILE = "suite.yaml";
    private static final String ENGINES_DIR = "engines";
    private static final Set<String> TYPES = Set.of("POSTGRES", "HIVE", "NEO4J");
    private static final Set<String> LANGUAGES = Set.of("SQL", "CYPHER");

    private final PackLocator packs;
    private final EngineProfileRepository engines;
    private final ObjectMapper json;
    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory())
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public EngineRegistry(PackLocator packs, EngineProfileRepository engines, ObjectMapper json) {
        this.packs = packs;
        this.engines = engines;
        this.json = json;
    }

    @Override
    public void run(ApplicationArguments args) {
        RegistrationReport report = registerAll();
        if (report.created() + report.updated() > 0) {
            log.info("引擎注册完成：新增 {}，更新 {}，跳过 {}",
                    report.created(), report.updated(), report.skipped());
        }
        report.problems().forEach(problem -> log.warn("引擎注册：{}", problem));
    }

    /** 扫描所有候选 pack 根目录并 upsert。返回统计，便于测试与启动日志。 */
    public RegistrationReport registerAll() {
        return register(packDirs());
    }

    /** 对给定 pack 目录注册。抽出来是为了让测试只扫临时目录，不受仓库内真实 pack 干扰。 */
    RegistrationReport register(List<Path> packDirs) {
        int created = 0;
        int updated = 0;
        int skipped = 0;
        List<String> problems = new ArrayList<>();
        Set<String> seenNames = new LinkedHashSet<>();

        for (Path file : engineFiles(packDirs)) {
            RawEngine raw;
            try {
                raw = read(file);
            } catch (IOException | RuntimeException ex) {
                skipped++;
                problems.add(file + " 解析失败：" + ex.getMessage());
                continue;
            }
            String problem = validate(raw);
            if (problem != null) {
                skipped++;
                problems.add(file + " 被拒绝：" + problem);
                continue;
            }
            String name = raw.name().trim().toLowerCase(Locale.ROOT);
            if (!seenNames.add(name)) {
                skipped++;
                problems.add(file + " 与更早的 pack 重复声明引擎 " + name + "，已忽略");
                continue;
            }
            if (upsert(raw, name)) {
                created++;
            } else {
                updated++;
            }
        }
        return new RegistrationReport(created, updated, skipped, List.copyOf(problems));
    }

    /** 按 pack 根目录收集 pack 目录（含 suite.yaml），按路径去重并排序，保证启动行为可复现。 */
    private List<Path> packDirs() {
        Set<Path> dirs = new LinkedHashSet<>();
        for (Path root : packs.candidateRoots()) {
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (Stream<Path> children = Files.list(root)) {
                children
                        .filter(Files::isDirectory)
                        .filter(dir -> Files.isRegularFile(dir.resolve(SUITE_FILE)))
                        .map(dir -> dir.toAbsolutePath().normalize())
                        .sorted(Comparator.comparing(Path::toString))
                        .forEach(dirs::add);
            } catch (IOException ex) {
                log.warn("扫描 {} 失败：{}", root, ex.getMessage());
            }
        }
        return List.copyOf(dirs);
    }

    /** 收集给定 pack 目录下的 {@code engines/*.yaml}。 */
    private List<Path> engineFiles(List<Path> packDirs) {
        Set<Path> files = new LinkedHashSet<>();
        for (Path packDir : packDirs) {
            Path enginesDir = packDir.resolve(ENGINES_DIR);
            if (!Files.isDirectory(enginesDir)) {
                continue;
            }
            try (Stream<Path> engineFiles = Files.list(enginesDir)) {
                engineFiles
                        .filter(path -> path.getFileName().toString().endsWith(".yaml"))
                        .map(path -> path.toAbsolutePath().normalize())
                        .sorted()
                        .forEach(files::add);
            } catch (IOException ex) {
                log.warn("扫描 {} 失败：{}", enginesDir, ex.getMessage());
            }
        }
        return List.copyOf(files);
    }

    private RawEngine read(Path file) throws IOException {
        RawEngineFile parsed = yaml.readValue(Files.readString(file), RawEngineFile.class);
        if (parsed == null || parsed.engine() == null) {
            throw new IllegalArgumentException("缺少顶层 engine 节点");
        }
        return parsed.engine();
    }

    private static String validate(RawEngine raw) {
        if (raw.name() == null || raw.name().isBlank()) {
            return "缺少 name";
        }
        if (raw.type() == null || !TYPES.contains(raw.type().trim().toUpperCase(Locale.ROOT))) {
            return "type 必须是 POSTGRES / HIVE / NEO4J，收到 " + raw.type();
        }
        if (raw.language() == null || !LANGUAGES.contains(raw.language().trim().toUpperCase(Locale.ROOT))) {
            return "language 必须是 SQL / CYPHER，收到 " + raw.language();
        }
        if (!Boolean.TRUE.equals(raw.readOnly())) {
            return "readOnly 必须为 true（平台只做只读查询）";
        }
        if (isBlank(raw.url()) && isBlank(raw.uri())) {
            return "缺少 url（JDBC）或 uri（Neo4j）";
        }
        return null;
    }

    /** @return true 表示新建，false 表示更新已有行 */
    private boolean upsert(RawEngine raw, String name) {
        EngineProfile profile = engines.findByName(name).orElseGet(() -> {
            EngineProfile fresh = new EngineProfile();
            fresh.setName(name);
            return fresh;
        });
        boolean isNew = profile.getId() == null;
        profile.setType(raw.type().trim().toUpperCase(Locale.ROOT));
        profile.setLanguage(raw.language().trim().toUpperCase(Locale.ROOT));
        profile.setConfig(config(raw));
        profile.setEnabled(true);
        engines.save(profile);
        return isNew;
    }

    /** 只写非敏感字段；密码保存占位符原文，不保存解析后的值。 */
    private String config(RawEngine raw) {
        Map<String, Object> config = new LinkedHashMap<>();
        putIfPresent(config, "dataset", raw.dataset());
        putIfPresent(config, "dialect", raw.dialect());
        putIfPresent(config, "url", raw.url());
        putIfPresent(config, "uri", raw.uri());
        putIfPresent(config, "username", raw.username());
        putIfPresent(config, "passwordRef", raw.password());
        putIfPresent(config, "owner", raw.owner());
        putIfPresent(config, "demoMode", raw.demoMode());
        config.put("readOnly", true);
        if (raw.timeoutMs() != null) {
            config.put("timeoutMs", raw.timeoutMs());
        }
        if (raw.maxRows() != null) {
            config.put("maxRows", raw.maxRows());
        }
        try {
            return json.writeValueAsString(config);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("引擎配置序列化失败：" + raw.name(), ex);
        }
    }

    private static void putIfPresent(Map<String, Object> target, String key, String value) {
        if (!isBlank(value)) {
            target.put(key, value.trim());
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** 注册统计。 */
    public record RegistrationReport(int created, int updated, int skipped, List<String> problems) {
    }

    // ---------------------------------------------------------------------
    // 原始结构：字段名与 engine.yaml 一一对应。
    // ---------------------------------------------------------------------

    record RawEngineFile(RawEngine engine) {
    }

    record RawEngine(
            String name,
            String type,
            String language,
            String dialect,
            String dataset,
            String url,
            String uri,
            String username,
            String password,
            Boolean readOnly,
            Integer timeoutMs,
            Integer maxRows,
            String owner,
            String demoMode
    ) {
    }
}

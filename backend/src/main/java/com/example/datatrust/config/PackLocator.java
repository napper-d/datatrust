package com.example.datatrust.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 定位 {@code packs/{packId}/} 目录。
 *
 * <p>配置里的相对路径取决于启动目录，容易踩坑，所以按以下顺序尝试，取第一个存在
 * {@code suite.yaml} 的目录：
 * <ol>
 *   <li>{@code datatrust.packs.root}</li>
 *   <li>{@code <cwd>/packs}</li>
 *   <li>从 {@code <cwd>} 逐级向上最多 6 层的 {@code packs/}</li>
 * </ol>
 *
 * <p>没有指定 packId 时不再回落到某个写死的名字：目录里只有一个 pack 才替用户选，
 * 有多个就要求显式指定。否则「支持多 pack」只是目录结构上的说法。
 */
@Component
public class PackLocator {

    private static final String SUITE_FILE = "suite.yaml";
    private static final int MAX_WALK_UP = 6;

    private final Path configuredRoot;

    public PackLocator(PackProperties properties) {
        this.configuredRoot = Path.of(properties.root()).toAbsolutePath().normalize();
    }

    public Path packDir(String packId) {
        String id = resolvePackId(packId);
        List<Path> tried = new ArrayList<>();
        for (Path root : candidateRoots()) {
            Path dir = root.resolve(id).normalize();
            tried.add(dir);
            if (Files.isRegularFile(dir.resolve(SUITE_FILE))) {
                return dir;
            }
        }
        throw new PackNotFoundException(id, tried);
    }

    public Path suiteYaml(String packId) {
        return packDir(packId).resolve(SUITE_FILE);
    }

    /**
     * 把请求里的 packId 变成确定的目录名。
     *
     * <p>为空时按磁盘上实际存在的 pack 决定：唯一一个才自动选，多个要求显式指定。
     */
    public String resolvePackId(String packId) {
        List<String> available = listPackIds();
        String id = choosePackId(packId, available);
        if (id != null) {
            return id;
        }
        throw new PackNotFoundException("(未指定)", candidateRoots());
    }

    /**
     * 纯函数部分：给定候选列表，决定用哪个 pack。
     *
     * @return 选中的 packId；显式指定时原样返回
     * @throws IllegalArgumentException 有多个候选却没指定
     */
    static String choosePackId(String requested, List<String> available) {
        if (requested != null && !requested.isBlank()) {
            return requirePackId(requested);
        }
        if (available.size() == 1) {
            return available.get(0);
        }
        if (available.isEmpty()) {
            return null;
        }
        throw new IllegalArgumentException("存在多个契约包，请显式指定 packId：" + available);
    }

    /** 候选根目录下所有可用的 pack（含 {@code suite.yaml}），按名字排序去重。 */
    public List<String> listPackIds() {
        Set<String> ids = new LinkedHashSet<>();
        for (Path root : candidateRoots()) {
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (var stream = Files.list(root)) {
                stream.filter(Files::isDirectory)
                        .filter(dir -> !dir.getFileName().toString().startsWith("_"))
                        .filter(dir -> Files.isRegularFile(dir.resolve(SUITE_FILE)))
                        .map(dir -> dir.getFileName().toString())
                        .sorted()
                        .forEach(ids::add);
            } catch (IOException ignored) {
                // 某个候选目录不可读不影响其它候选。
            }
        }
        return List.copyOf(ids);
    }

    /** 当前真正命中的 packs 根目录，用于在界面上告诉用户「文件应该放哪」。 */
    public Path packsRoot() {
        for (Path root : candidateRoots()) {
            if (Files.isDirectory(root)) {
                return root;
            }
        }
        return configuredRoot;
    }

    public List<Path> candidateRoots() {
        Set<Path> roots = new LinkedHashSet<>();
        roots.add(configuredRoot);
        Path cursor = Path.of("").toAbsolutePath().normalize();
        roots.add(cursor.resolve("packs"));
        for (int i = 0; i < MAX_WALK_UP && cursor.getParent() != null; i++) {
            cursor = cursor.getParent();
            roots.add(cursor.resolve("packs"));
        }
        return List.copyOf(roots);
    }

    private static String requirePackId(String packId) {
        String id = packId.trim();
        if (id.startsWith(".") || id.contains("..") || id.contains("/") || id.contains("\\")) {
            throw new IllegalArgumentException("非法 packId：" + packId);
        }
        return id;
    }
}

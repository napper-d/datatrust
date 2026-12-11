package com.example.datatrust.config;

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
        String id = requirePackId(packId);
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
        String id = packId == null || packId.isBlank() ? "movie-dw" : packId.trim();
        if (id.startsWith(".") || id.contains("..") || id.contains("/") || id.contains("\\")) {
            throw new IllegalArgumentException("非法 packId：" + packId);
        }
        return id;
    }
}

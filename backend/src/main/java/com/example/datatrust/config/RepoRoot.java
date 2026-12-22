package com.example.datatrust.config;

import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.stereotype.Component;

/**
 * 定位 DataTrust 仓库根目录（{@code scripts/} 与 {@code packs/} 的父目录）。
 *
 * <p>从 {@link PackLocator#packsRoot()} 的父目录开始找；找不到 {@code scripts/run_bootstrap.py}
 * 时再从当前工作目录逐级向上找，保证从仓库根或 {@code backend/} 启动都能工作。
 */
@Component
public class RepoRoot {

    private static final int MAX_WALK_UP = 6;
    private static final String MARKER = "scripts/run_bootstrap.py";

    private final Path root;

    public RepoRoot(PackLocator packs) {
        Path packsRoot = packs.packsRoot().toAbsolutePath().normalize();
        Path parent = packsRoot.getParent();
        if (parent != null && Files.isRegularFile(parent.resolve(MARKER))) {
            this.root = parent;
            return;
        }
        Path cursor = Path.of("").toAbsolutePath().normalize();
        for (int i = 0; i <= MAX_WALK_UP; i++) {
            if (Files.isRegularFile(cursor.resolve(MARKER))) {
                this.root = cursor;
                return;
            }
            if (cursor.getParent() == null) {
                break;
            }
            cursor = cursor.getParent();
        }
        this.root = parent != null ? parent : Path.of("").toAbsolutePath().normalize();
    }

    public Path root() {
        return root;
    }

    public Path scriptsDir() {
        return root.resolve("scripts");
    }
}

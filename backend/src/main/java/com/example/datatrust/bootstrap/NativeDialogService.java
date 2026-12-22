package com.example.datatrust.bootstrap;

import com.example.datatrust.config.BootstrapProperties;
import com.example.datatrust.config.RepoRoot;
import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 本机桌面动作：原生目录/文件选择对话框、在文件管理器中打开目录。
 *
 * <p>后端与用户在同一台 Windows 桌面上运行，所以由后端启动一个隐藏的 PowerShell 进程弹出
 * 系统对话框（{@code scripts/native_dialog.ps1}），结果写入 UTF-8 临时文件再读回，避免控制台
 * 代码页把中文路径弄乱。浏览器端只负责显示结果，不经过上传。
 */
@Service
public class NativeDialogService {

    private static final Logger log = LoggerFactory.getLogger(NativeDialogService.class);

    private final BootstrapProperties properties;
    private final RepoRoot repoRoot;

    public NativeDialogService(BootstrapProperties properties, RepoRoot repoRoot) {
        this.properties = properties;
        this.repoRoot = repoRoot;
    }

    /** @return 选中的目录绝对路径；用户取消返回 {@code null} */
    public String chooseDirectory(String title, String initialDir) {
        return choose("Directory", title, initialDir, null);
    }

    /** @return 选中的文件绝对路径；用户取消返回 {@code null} */
    public String chooseFile(String title, String initialDir, String filter) {
        return choose("File", title, initialDir, filter);
    }

    private String choose(String mode, String title, String initialDir, String filter) {
        if (!isWindows()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST,
                    "原生对话框仅支持 Windows 本机桌面（当前系统：" + System.getProperty("os.name", "unknown") + "）");
        }
        Path script = repoRoot.scriptsDir().resolve("native_dialog.ps1");
        if (!Files.isRegularFile(script)) {
            throw new ApiException(ErrorCode.INTERNAL, "找不到原生对话框脚本：" + script);
        }
        Path out = null;
        try {
            out = Files.createTempFile("datatrust-dialog-", ".txt");
            List<String> command = new ArrayList<>(List.of(
                    properties.powershell(), "-NoProfile", "-STA", "-WindowStyle", "Hidden",
                    "-ExecutionPolicy", "Bypass", "-File", script.toString(),
                    "-Mode", mode, "-OutFile", out.toString()));
            if (title != null && !title.isBlank()) {
                command.addAll(List.of("-Title", title.trim()));
            }
            if (initialDir != null && !initialDir.isBlank()) {
                Path dir = Path.of(initialDir.trim()).toAbsolutePath().normalize();
                if (Files.isDirectory(dir)) {
                    command.addAll(List.of("-InitialDir", dir.toString()));
                }
            }
            if (filter != null && !filter.isBlank()) {
                command.addAll(List.of("-Filter", filter.trim()));
            }
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            boolean finished = process.waitFor(properties.timeoutSeconds(), TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new ApiException(ErrorCode.INTERNAL,
                        "等待系统对话框超时（" + properties.timeoutSeconds() + " 秒）");
            }
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            if (!Files.isRegularFile(out)) {
                throw new ApiException(ErrorCode.INTERNAL,
                        "系统对话框没有返回结果（exit " + process.exitValue() + "）"
                                + (output.isEmpty() ? "" : "：" + output));
            }
            String text = Files.readString(out, StandardCharsets.UTF_8);
            String[] lines = text.split("\\R", 2);
            if (lines.length == 0 || lines[0].isBlank()) {
                throw new ApiException(ErrorCode.INTERNAL, "系统对话框返回了空结果");
            }
            if ("CANCELLED".equals(lines[0].trim())) {
                return null;
            }
            if (!"SELECTED".equals(lines[0].trim()) || lines.length < 2 || lines[1].isBlank()) {
                throw new ApiException(ErrorCode.INTERNAL, "系统对话框返回了无法识别的内容：" + text);
            }
            return lines[1].trim();
        } catch (IOException ex) {
            throw new ApiException(ErrorCode.INTERNAL, "无法打开系统对话框：" + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApiException(ErrorCode.INTERNAL, "等待系统对话框时被中断");
        } finally {
            if (out != null) {
                try {
                    Files.deleteIfExists(out);
                } catch (IOException ignored) {
                    // 临时文件清理失败不影响结果。
                }
            }
        }
    }

    /** 在系统文件管理器中打开一个已存在的目录。 */
    public String openDirectory(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "缺少 path 字段");
        }
        Path dir = Path.of(rawPath.trim()).toAbsolutePath().normalize();
        if (!Files.isDirectory(dir)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "目录不存在：" + dir, Map.of("path", dir.toString()));
        }
        try {
            List<String> command;
            if (isWindows()) {
                command = List.of("explorer.exe", dir.toString());
            } else if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac")) {
                command = List.of("open", dir.toString());
            } else {
                command = List.of("xdg-open", dir.toString());
            }
            new ProcessBuilder(command).start();
            return dir.toString();
        } catch (IOException ex) {
            log.warn("无法打开目录 {}", dir, ex);
            throw new ApiException(ErrorCode.INTERNAL, "无法打开目录：" + ex.getMessage());
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }
}

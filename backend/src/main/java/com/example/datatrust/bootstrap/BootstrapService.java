package com.example.datatrust.bootstrap;

import com.example.datatrust.config.BootstrapProperties;
import com.example.datatrust.config.PackLocator;
import com.example.datatrust.config.RepoRoot;
import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import com.example.datatrust.web.dto.BootstrapJobView;
import com.example.datatrust.web.dto.BootstrapPlanView;
import com.example.datatrust.web.dto.BootstrapRequest;
import jakarta.annotation.PreDestroy;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

/**
 * 页面一键装载：读取 {@code packs/<id>/bootstrap.yaml}，通过
 * {@code scripts/run_bootstrap.py} 异步执行数据装载步骤并缓存日志。
 *
 * <p>这里不重新实现装载逻辑，也不启动容器：步骤、loader 与参数都在 pack 的
 * {@code bootstrap.yaml} 里，脚本可独立运行；本服务只负责校验请求、启动子进程与汇报进度。
 * 同一 pack 同时只允许一个任务在跑。
 */
@Service
public class BootstrapService {

    private static final Logger log = LoggerFactory.getLogger(BootstrapService.class);
    private static final int MAX_LOG_CHARS = 200_000;
    private static final int MAX_JOBS = 30;

    private final PackLocator packs;
    private final BootstrapProperties properties;
    private final RepoRoot repoRoot;
    private final Map<String, Job> jobs = new LinkedHashMap<>();
    private final Object lock = new Object();

    public BootstrapService(PackLocator packs, BootstrapProperties properties, RepoRoot repoRoot) {
        this.packs = packs;
        this.properties = properties;
        this.repoRoot = repoRoot;
    }

    // -----------------------------------------------------------------------
    // 计划（只读）
    // -----------------------------------------------------------------------

    public BootstrapPlanView plan(String packId) {
        Path dir = packs.packDir(packId);
        String id = dir.getFileName().toString();
        BootstrapJobView latest;
        synchronized (lock) {
            Job last = latestJobFor(id);
            latest = last == null ? null : last.view();
        }
        String defaultData = firstNonBlank(properties.dataDir(), properties.etlRepo());
        String defaultEtl = firstNonBlank(properties.etlRepo(), properties.dataDir());
        Path file = dir.resolve("bootstrap.yaml");
        if (!Files.isRegularFile(file)) {
            return new BootstrapPlanView(id, false, "", List.of(), defaultData, defaultEtl, latest,
                    "该契约包没有 bootstrap.yaml；可把装载步骤写进 pack 后重试，或按 docs/extending.md 用脚本手工装载");
        }
        Map<String, Object> bootstrap;
        try {
            Map<String, Object> root = new Yaml().load(Files.readString(file, StandardCharsets.UTF_8));
            Object node = root == null ? null : root.get("bootstrap");
            if (!(node instanceof Map<?, ?> map)) {
                return new BootstrapPlanView(id, false, "", List.of(), defaultData, defaultEtl, latest,
                        "bootstrap.yaml 缺少顶层 bootstrap 映射");
            }
            bootstrap = castMap(map);
        } catch (Exception ex) {
            return new BootstrapPlanView(id, false, "", List.of(), defaultData, defaultEtl, latest,
                    "bootstrap.yaml 解析失败：" + message(ex));
        }
        List<BootstrapPlanView.Step> steps = new ArrayList<>();
        Object rawSteps = bootstrap.get("steps");
        if (rawSteps instanceof List<?> list) {
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> map)) {
                    continue;
                }
                Map<String, Object> step = castMap(map);
                String stepId = string(step.get("id"));
                if (stepId.isBlank()) {
                    continue;
                }
                steps.add(new BootstrapPlanView.Step(
                        stepId,
                        string(step.get("loader")).toLowerCase(),
                        string(step.get("description"))));
            }
        }
        return new BootstrapPlanView(id, true, string(bootstrap.get("description")), List.copyOf(steps),
                defaultData, defaultEtl, latest, null);
    }

    // -----------------------------------------------------------------------
    // 启动任务
    // -----------------------------------------------------------------------

    public BootstrapJobView start(String packId, BootstrapRequest request) {
        BootstrapPlanView plan = plan(packId);
        if (!plan.available()) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, plan.message() == null
                    ? "该契约包没有可用的 bootstrap.yaml" : plan.message());
        }
        BootstrapRequest req = request == null ? new BootstrapRequest(null, null, null, null) : request;
        Path root = repoRoot.root();
        String dataDir = normalizeDir(req.dataDir(), "数据目录", root);
        String etlRepo = normalizeDir(req.etlRepo(), "ETL 仓库目录", root);
        if (dataDir.isBlank()) {
            dataDir = normalizeDir(properties.dataDir(), "数据目录", root);
        }
        if (etlRepo.isBlank()) {
            etlRepo = normalizeDir(properties.etlRepo(), "ETL 仓库目录", root);
        }

        List<String> known = plan.steps().stream().map(BootstrapPlanView.Step::id).toList();
        List<String> selected = new ArrayList<>();
        if (req.steps() != null) {
            for (String raw : req.steps()) {
                if (raw == null || raw.isBlank()) {
                    continue;
                }
                String step = raw.trim();
                if (!known.contains(step)) {
                    throw new ApiException(ErrorCode.INVALID_REQUEST,
                            "未知步骤：" + step + "（可用步骤：" + String.join(", ", known) + "）");
                }
                if (!selected.contains(step)) {
                    selected.add(step);
                }
            }
            if (!req.steps().isEmpty() && selected.isEmpty()) {
                throw new ApiException(ErrorCode.INVALID_REQUEST, "steps 不能全为空");
            }
        }
        List<String> displaySteps = selected.isEmpty() ? known : List.copyOf(selected);
        boolean force = Boolean.TRUE.equals(req.force());

        Path runner = root.resolve("scripts").resolve("run_bootstrap.py");
        if (!Files.isRegularFile(runner)) {
            throw new ApiException(ErrorCode.INTERNAL, "找不到装载入口脚本：" + runner);
        }

        List<String> command = new ArrayList<>(List.of(
                properties.python(), "-X", "utf8", "-B", runner.toString(),
                "--pack", plan.packId(),
                "--python", properties.python(),
                "--powershell", properties.powershell()));
        if (!dataDir.isBlank()) {
            command.addAll(List.of("--data-dir", dataDir));
        }
        if (!etlRepo.isBlank()) {
            command.addAll(List.of("--etl-repo", etlRepo));
        }
        if (!selected.isEmpty()) {
            command.addAll(List.of("--steps", String.join(",", selected)));
        }
        if (force) {
            command.add("--force");
        }

        Job job;
        synchronized (lock) {
            for (Job existing : jobs.values()) {
                if (existing.packId.equals(plan.packId()) && existing.running()) {
                    throw new ApiException(ErrorCode.STATE_CONFLICT,
                            "契约包 " + plan.packId() + " 正在装载中，请等待当前任务结束",
                            Map.of("jobId", existing.jobId, "status", existing.status));
                }
            }
            job = new Job(newJobId(), plan.packId(), dataDir, etlRepo, displaySteps, force, List.copyOf(command));
            jobs.put(job.jobId, job);
            prune();
        }
        Thread.ofVirtual().name("bootstrap-" + job.jobId).start(() -> execute(job, runner.getParent().getParent(), command));
        return job.view();
    }

    public BootstrapJobView job(String packId, String jobId) {
        String id = packs.resolvePackId(packId);
        synchronized (lock) {
            Job job = jobs.get(jobId);
            if (job == null || !job.packId.equals(id)) {
                throw new ApiException(ErrorCode.NOT_FOUND, "装载任务不存在：" + jobId, Map.of("jobId", jobId));
            }
            return job.view();
        }
    }

    // -----------------------------------------------------------------------
    // 子进程执行
    // -----------------------------------------------------------------------

    private void execute(Job job, Path workDir, List<String> command) {
        Process process = null;
        try {
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.directory(workDir.toFile());
            builder.redirectErrorStream(true);
            process = builder.start();
            job.attach(process);
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    job.append(line);
                }
            }
            int exit = process.waitFor();
            job.finish(exit == 0 ? "SUCCEEDED" : "FAILED", exit);
            log.info("一键装载任务 {} 结束：pack={} status={} exit={}", job.jobId, job.packId, job.status, exit);
        } catch (IOException ex) {
            job.append("无法启动装载进程：" + message(ex));
            job.finish("FAILED", null);
            log.warn("一键装载任务 {} 启动失败", job.jobId, ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
            job.append("装载任务被中断");
            job.finish("FAILED", null);
        }
    }

    @PreDestroy
    public void shutdown() {
        synchronized (lock) {
            for (Job job : jobs.values()) {
                job.destroy();
            }
        }
    }

    // -----------------------------------------------------------------------
    // 辅助
    // -----------------------------------------------------------------------

    private String normalizeDir(String raw, String label, Path root) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        Path path = Path.of(raw.trim());
        if (!path.isAbsolute()) {
            path = root.resolve(path);
        }
        path = path.toAbsolutePath().normalize();
        if (!Files.isDirectory(path)) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, label + "不存在：" + path, Map.of("path", path.toString()));
        }
        return path.toString();
    }

    private Job latestJobFor(String packId) {
        Job latest = null;
        for (Job job : jobs.values()) {
            if (job.packId.equals(packId) && (latest == null || !job.startedAt.isBefore(latest.startedAt))) {
                latest = job;
            }
        }
        return latest;
    }

    /** 只保留最近 {@value #MAX_JOBS} 个已结束任务，正在运行的不删。 */
    private void prune() {
        if (jobs.size() <= MAX_JOBS) {
            return;
        }
        var iterator = jobs.entrySet().iterator();
        while (jobs.size() > MAX_JOBS && iterator.hasNext()) {
            Job candidate = iterator.next().getValue();
            if (!candidate.running()) {
                iterator.remove();
            }
        }
    }

    private static String newJobId() {
        return "boot-" + UUID.randomUUID().toString().substring(0, 8);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Map<?, ?> map) {
        return (Map<String, Object>) map;
    }

    private static String string(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first.trim();
        }
        return second == null ? "" : second.trim();
    }

    private static String message(Exception ex) {
        return ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
    }

    /** 一次装载任务的可变状态；日志只保留尾部 {@value #MAX_LOG_CHARS} 个字符。 */
    private static final class Job {
        final String jobId;
        final String packId;
        final String dataDir;
        final String etlRepo;
        final List<String> steps;
        final boolean force;
        final List<String> command;
        final Instant startedAt = Instant.now();
        volatile Instant finishedAt;
        volatile String status = "RUNNING";
        volatile Integer exitCode;
        private final StringBuilder logBuffer = new StringBuilder();
        private boolean truncated;
        private Process process;

        Job(String jobId, String packId, String dataDir, String etlRepo,
                List<String> steps, boolean force, List<String> command) {
            this.jobId = jobId;
            this.packId = packId;
            this.dataDir = dataDir;
            this.etlRepo = etlRepo;
            this.steps = steps;
            this.force = force;
            this.command = command;
        }

        boolean running() {
            return "RUNNING".equals(status);
        }

        synchronized void attach(Process process) {
            this.process = process;
        }

        synchronized void append(String line) {
            logBuffer.append(line).append('\n');
            if (logBuffer.length() > MAX_LOG_CHARS) {
                logBuffer.delete(0, logBuffer.length() - MAX_LOG_CHARS);
                truncated = true;
            }
        }

        synchronized void finish(String finalStatus, Integer exit) {
            this.status = finalStatus;
            this.exitCode = exit;
            this.finishedAt = Instant.now();
            this.process = null;
        }

        synchronized void destroy() {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }

        synchronized BootstrapJobView view() {
            return new BootstrapJobView(
                    jobId, packId, status, exitCode, startedAt, finishedAt,
                    dataDir, etlRepo, steps, force, command, logBuffer.toString(), truncated);
        }
    }
}

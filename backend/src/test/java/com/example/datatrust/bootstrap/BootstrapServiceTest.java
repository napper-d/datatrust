package com.example.datatrust.bootstrap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.datatrust.config.BootstrapProperties;
import com.example.datatrust.config.PackLocator;
import com.example.datatrust.config.PackNotFoundException;
import com.example.datatrust.config.PackProperties;
import com.example.datatrust.config.RepoRoot;
import com.example.datatrust.web.ApiException;
import com.example.datatrust.web.ErrorCode;
import com.example.datatrust.web.dto.BootstrapPlanView;
import com.example.datatrust.web.dto.BootstrapRequest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 一键装载计划解析与请求校验（不真正启动子进程）。 */
class BootstrapServiceTest {

    @TempDir
    Path temp;

    private BootstrapService service;
    private Path packsDir;

    @BeforeEach
    void setUp() throws IOException {
        packsDir = temp.resolve("packs");
        Path demo = packsDir.resolve("demo");
        Files.createDirectories(demo.resolve("bootstrap"));
        Files.writeString(demo.resolve("suite.yaml"), "suite:\n  id: demo\n");
        Files.writeString(demo.resolve("bootstrap.yaml"), """
                bootstrap:
                  id: demo
                  description: demo 数据装载
                  steps:
                    - id: postgres
                      loader: pg
                      description: 重建 demo 库
                      options:
                        database: demo_sample
                    - id: graph
                      loader: neo4j
                      description: 导入图数据
                """);
        Path plain = packsDir.resolve("plain");
        Files.createDirectories(plain);
        Files.writeString(plain.resolve("suite.yaml"), "suite:\n  id: plain\n");

        PackLocator locator = new PackLocator(new PackProperties(packsDir.toString()));
        RepoRoot repoRoot = new RepoRoot(locator);
        BootstrapProperties properties = new BootstrapProperties("python", "powershell", temp.toString(), "", 5);
        service = new BootstrapService(locator, properties, repoRoot);
    }

    @Test
    void planListsStepsAndDefaults() {
        BootstrapPlanView plan = service.plan("demo");
        assertTrue(plan.available());
        assertEquals("demo", plan.packId());
        assertEquals("demo 数据装载", plan.description());
        assertEquals(List.of("postgres", "graph"), plan.steps().stream().map(BootstrapPlanView.Step::id).toList());
        assertEquals(List.of("pg", "neo4j"), plan.steps().stream().map(BootstrapPlanView.Step::loader).toList());
        assertEquals("重建 demo 库", plan.steps().get(0).description());
        assertEquals(temp.toString(), plan.defaultDataDir());
        assertEquals(temp.toString(), plan.defaultEtlRepo());
        assertNull(plan.latestJob());
        assertNull(plan.message());
    }

    @Test
    void planWithoutBootstrapYamlIsUnavailable() {
        BootstrapPlanView plan = service.plan("plain");
        assertFalse(plan.available());
        assertTrue(plan.steps().isEmpty());
        assertNotNull(plan.message());
    }

    @Test
    void startRejectsMissingDataDirAndUnknownStep() {
        ApiException missing = assertThrows(ApiException.class, () -> service.start(
                "demo", new BootstrapRequest(temp.resolve("nope").toString(), null, null, null)));
        assertEquals(ErrorCode.INVALID_REQUEST, missing.getCode());
        assertTrue(missing.getMessage().contains("数据目录不存在"));

        ApiException unknown = assertThrows(ApiException.class, () -> service.start(
                "demo", new BootstrapRequest(temp.toString(), temp.toString(), List.of("postgres", "nope"), null)));
        assertEquals(ErrorCode.INVALID_REQUEST, unknown.getCode());
        assertTrue(unknown.getMessage().contains("未知步骤"));
    }

    @Test
    void startWithoutBootstrapYamlIsRejected() {
        ApiException ex = assertThrows(ApiException.class, () -> service.start("plain", null));
        assertEquals(ErrorCode.INVALID_REQUEST, ex.getCode());
    }

    @Test
    void unknownJobIsNotFound() {
        ApiException ex = assertThrows(ApiException.class, () -> service.job("demo", "boot-missing"));
        assertEquals(ErrorCode.NOT_FOUND, ex.getCode());
    }

    @Test
    void unknownPackIsPackNotFound() {
        PackNotFoundException ex = assertThrows(PackNotFoundException.class, () -> service.plan("does-not-exist"));
        assertTrue(ex.getMessage().contains("does-not-exist"));
    }
}

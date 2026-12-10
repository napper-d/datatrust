package com.example.datatrust.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 最小系统信息端点。前端启动时可用它确认后端可达。
 */
@RestController
@RequestMapping("/api")
public class ApiInfoController {

    @GetMapping
    public ApiInfo info() {
        return new ApiInfo("DataTrust", "0.1.0", "UP");
    }

    public record ApiInfo(String name, String version, String status) {
    }
}

package com.example.datatrust.web;

import com.example.datatrust.web.dto.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 最小系统信息端点。前端启动时可用它确认后端可达。
 */
@Tag(name = "system", description = "系统信息、本机原生目录/文件选择与打开目录（对话框仅支持 Windows 本机桌面）")
@RestController
@RequestMapping("/api")
public class ApiInfoController {

    private static final String API_INFO_EXAMPLE =
            "{\"name\":\"DataTrust\",\"version\":\"0.1.0\",\"status\":\"UP\"}";

    private static final String ERR_INTERNAL =
            "{\"code\":\"INTERNAL\",\"message\":\"服务内部错误\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    @Operation(summary = "服务信息与存活状态",
            description = "返回服务名、版本与状态，前端启动时用它确认后端可达。不访问数据库，也不要求任何被测引擎在线。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "服务信息",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ApiInfo.class),
                        examples = @ExampleObject(name = "服务正常", value = API_INFO_EXAMPLE))),
        @ApiResponse(
                responseCode = "500",
                description = "未预期错误（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @GetMapping
    public ApiInfo info() {
        return new ApiInfo("DataTrust", "0.1.0", "UP");
    }

    @Schema(description = "服务名、版本与存活状态")
    public record ApiInfo(
            @Schema(description = "服务名", example = "DataTrust") String name,
            @Schema(description = "后端版本号", example = "0.1.0") String version,
            @Schema(description = "服务状态；能返回响应即为 UP", example = "UP") String status) {
    }
}

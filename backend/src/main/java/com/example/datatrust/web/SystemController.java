package com.example.datatrust.web;

import com.example.datatrust.bootstrap.NativeDialogService;
import com.example.datatrust.web.dto.ChoosePathRequest;
import com.example.datatrust.web.dto.ChoosePathResult;
import com.example.datatrust.web.dto.ErrorResponse;
import com.example.datatrust.web.dto.OpenDirectoryRequest;
import com.example.datatrust.web.dto.OpenDirectoryResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 本机桌面动作：原生目录/文件选择与打开目录。
 *
 * <p>对话框由后端在用户本机桌面弹出，选中的路径直接返回给页面；不经过浏览器上传。
 */
@Tag(name = "system", description = "系统信息、本机原生目录/文件选择与打开目录（对话框仅支持 Windows 本机桌面）")
@RestController
@RequestMapping("/api/system")
public class SystemController {

    private static final String DIR_SELECTED_EXAMPLE = "{\"selected\":true,\"path\":\"C:/work/etl-repo\"}";

    private static final String FILE_SELECTED_EXAMPLE =
            "{\"selected\":true,\"path\":\"C:/work/etl-repo/data/sample.sqlite\"}";

    private static final String CANCELLED_EXAMPLE = "{\"selected\":false}";

    private static final String OPENED_EXAMPLE = "{\"opened\":true,\"path\":\"C:/work/etl-repo\"}";

    private static final String ERR_NOT_WINDOWS =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"原生对话框仅支持 Windows 本机桌面（当前系统：Linux）\","
                    + "\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_MISSING_PATH =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"缺少 path 字段\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_DIR_NOT_FOUND =
            "{\"code\":\"INVALID_REQUEST\",\"message\":\"目录不存在：C:\\\\work\\\\missing\","
                    + "\"details\":{\"path\":\"C:\\\\work\\\\missing\"},\"traceId\":\"6f1c2a9b\"}";

    private static final String ERR_INTERNAL =
            "{\"code\":\"INTERNAL\",\"message\":\"等待系统对话框超时（180 秒）\",\"details\":{},\"traceId\":\"6f1c2a9b\"}";

    private final NativeDialogService dialogs;

    public SystemController(NativeDialogService dialogs) {
        this.dialogs = dialogs;
    }

    @Operation(summary = "弹出系统目录选择对话框；取消时 selected=false",
            description = "在本机 Windows 桌面弹出系统目录选择框（PowerShell + 现代 IFileOpenDialog，per-monitor DPI aware），"
                    + "返回选中的绝对路径；用户取消返回 selected=false 且省略 path。对话框由后端进程在用户桌面弹出，"
                    + "需要后端从交互式桌面会话启动；不经过浏览器上传，也不读取目录内容。请求体可省略；"
                    + "title 与 initialDir 可选，initialDir 不是已存在目录时忽略。非 Windows 系统返回 400 INVALID_REQUEST；"
                    + "缺少 scripts/native_dialog.ps1、等待超时（默认 180 秒）或对话框未返回结果返回 500 INTERNAL。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "用户选中的目录（selected=true）或取消（selected=false，省略 path）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ChoosePathResult.class),
                        examples = {
                            @ExampleObject(name = "选中目录", value = DIR_SELECTED_EXAMPLE),
                            @ExampleObject(name = "用户取消", value = CANCELLED_EXAMPLE)
                        })),
        @ApiResponse(
                responseCode = "400",
                description = "当前系统不是 Windows，无法弹出原生对话框（INVALID_REQUEST）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "非 Windows 系统", value = ERR_NOT_WINDOWS))),
        @ApiResponse(
                responseCode = "500",
                description = "找不到对话框脚本、等待超时或对话框未返回可识别结果（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "等待超时", value = ERR_INTERNAL)))
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = false,
            description = "可选：对话框标题与初始目录",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ChoosePathRequest.class),
                    examples = @ExampleObject(name = "选择数据目录",
                            value = "{\"title\":\"选择数据目录\",\"initialDir\":\"C:/work/etl-repo\"}")))
    @PostMapping("/choose-directory")
    public ChoosePathResult chooseDirectory(@RequestBody(required = false) ChoosePathRequest request) {
        String path = dialogs.chooseDirectory(
                request == null ? null : request.title(),
                request == null ? null : request.initialDir());
        return new ChoosePathResult(path != null, path);
    }

    @Operation(summary = "弹出系统文件选择对话框；取消时 selected=false",
            description = "在本机 Windows 桌面弹出系统文件选择框（OpenFileDialog），返回选中的绝对路径；"
                    + "用户取消返回 selected=false 且省略 path。请求体可省略；title、initialDir 与 filter 可选，"
                    + "filter 用 WinForms 过滤串格式（如 \"JSON 文件 (*.json)|*.json|所有文件 (*.*)|*.*\"），缺省为"
                    + " \"All files (*.*)|*.*\"；initialDir 不是已存在目录时忽略。非 Windows 系统返回 400 INVALID_REQUEST；"
                    + "缺少脚本、等待超时（默认 180 秒）或对话框未返回结果返回 500 INTERNAL。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "用户选中的文件（selected=true）或取消（selected=false，省略 path）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ChoosePathResult.class),
                        examples = {
                            @ExampleObject(name = "选中文件", value = FILE_SELECTED_EXAMPLE),
                            @ExampleObject(name = "用户取消", value = CANCELLED_EXAMPLE)
                        })),
        @ApiResponse(
                responseCode = "400",
                description = "当前系统不是 Windows，无法弹出原生对话框（INVALID_REQUEST）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "非 Windows 系统", value = ERR_NOT_WINDOWS))),
        @ApiResponse(
                responseCode = "500",
                description = "找不到对话框脚本、等待超时或对话框未返回可识别结果（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "等待超时", value = ERR_INTERNAL)))
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = false,
            description = "可选：对话框标题、初始目录与文件类型过滤串",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = ChoosePathRequest.class),
                    examples = @ExampleObject(name = "选择 sample.sqlite",
                            value = "{\"title\":\"选择 sample.sqlite\",\"initialDir\":\"C:/work/etl-repo/data\","
                                    + "\"filter\":\"SQLite (*.sqlite)|*.sqlite|所有文件 (*.*)|*.*\"}")))
    @PostMapping("/choose-file")
    public ChoosePathResult chooseFile(@RequestBody(required = false) ChoosePathRequest request) {
        String path = dialogs.chooseFile(
                request == null ? null : request.title(),
                request == null ? null : request.initialDir(),
                request == null ? null : request.filter());
        return new ChoosePathResult(path != null, path);
    }

    @Operation(summary = "在系统文件管理器中打开目录",
            description = "在系统文件管理器中打开一个已存在的目录（Windows 用 explorer.exe，macOS 用 open，Linux 用 xdg-open），"
                    + "返回规范化后的绝对路径。不创建目录、不读取目录内容。页面已不再提供「打开目录」按钮，接口保留供本机调用。"
                    + "请求体为空、缺少 path 字段或目录不存在返回 400 INVALID_REQUEST（目录不存在时 details.path 给出解析后的路径）；"
                    + "无法启动文件管理器返回 500 INTERNAL。")
    @ApiResponses({
        @ApiResponse(
                responseCode = "200",
                description = "已打开目录，返回规范化后的绝对路径",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = OpenDirectoryResult.class),
                        examples = @ExampleObject(name = "已打开", value = OPENED_EXAMPLE))),
        @ApiResponse(
                responseCode = "400",
                description = "请求体为空、缺少 path 字段或目录不存在（INVALID_REQUEST）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = {
                            @ExampleObject(name = "缺少 path", value = ERR_MISSING_PATH),
                            @ExampleObject(name = "目录不存在", value = ERR_DIR_NOT_FOUND)
                        })),
        @ApiResponse(
                responseCode = "500",
                description = "无法启动系统文件管理器（INTERNAL）",
                content = @Content(
                        mediaType = "application/json",
                        schema = @Schema(implementation = ErrorResponse.class),
                        examples = @ExampleObject(name = "内部错误", value = ERR_INTERNAL)))
    })
    @io.swagger.v3.oas.annotations.parameters.RequestBody(
            required = true,
            description = "要打开的已存在目录",
            content = @Content(
                    mediaType = "application/json",
                    schema = @Schema(implementation = OpenDirectoryRequest.class),
                    examples = @ExampleObject(name = "打开数据目录", value = "{\"path\":\"C:/work/etl-repo\"}")))
    @PostMapping("/open-directory")
    public OpenDirectoryResult openDirectory(@RequestBody OpenDirectoryRequest request) {
        if (request == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "请求体不能为空");
        }
        String opened = dialogs.openDirectory(request.path());
        return new OpenDirectoryResult(true, opened);
    }
}

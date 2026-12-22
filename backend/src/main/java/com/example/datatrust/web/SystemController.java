package com.example.datatrust.web;

import com.example.datatrust.bootstrap.NativeDialogService;
import com.example.datatrust.web.dto.ChoosePathRequest;
import com.example.datatrust.web.dto.ChoosePathResult;
import com.example.datatrust.web.dto.OpenDirectoryRequest;
import com.example.datatrust.web.dto.OpenDirectoryResult;
import io.swagger.v3.oas.annotations.Operation;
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
@Tag(name = "system")
@RestController
@RequestMapping("/api/system")
public class SystemController {

    private final NativeDialogService dialogs;

    public SystemController(NativeDialogService dialogs) {
        this.dialogs = dialogs;
    }

    @Operation(summary = "弹出系统目录选择对话框；取消时 selected=false")
    @PostMapping("/choose-directory")
    public ChoosePathResult chooseDirectory(@RequestBody(required = false) ChoosePathRequest request) {
        String path = dialogs.chooseDirectory(
                request == null ? null : request.title(),
                request == null ? null : request.initialDir());
        return new ChoosePathResult(path != null, path);
    }

    @Operation(summary = "弹出系统文件选择对话框；取消时 selected=false")
    @PostMapping("/choose-file")
    public ChoosePathResult chooseFile(@RequestBody(required = false) ChoosePathRequest request) {
        String path = dialogs.chooseFile(
                request == null ? null : request.title(),
                request == null ? null : request.initialDir(),
                request == null ? null : request.filter());
        return new ChoosePathResult(path != null, path);
    }

    @Operation(summary = "在系统文件管理器中打开目录")
    @PostMapping("/open-directory")
    public OpenDirectoryResult openDirectory(@RequestBody OpenDirectoryRequest request) {
        if (request == null) {
            throw new ApiException(ErrorCode.INVALID_REQUEST, "请求体不能为空");
        }
        String opened = dialogs.openDirectory(request.path());
        return new OpenDirectoryResult(true, opened);
    }
}

package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 在系统文件管理器中打开目录的请求。 */
@Schema(description = "打开目录的请求体")
public record OpenDirectoryRequest(
        @Schema(description = "要打开的已存在目录（绝对路径或相对仓库根目录的路径）；必填", example = "C:/work/etl-repo")
        String path
) {
}

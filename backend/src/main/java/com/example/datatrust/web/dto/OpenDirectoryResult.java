package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 在系统文件管理器中打开目录的结果。 */
@Schema(description = "打开目录的结果")
public record OpenDirectoryResult(
        @Schema(description = "固定为 true；失败时返回错误响应而不是此对象", example = "true")
        boolean opened,
        @Schema(description = "规范化后的绝对路径", example = "C:/work/etl-repo")
        String path
) {
}

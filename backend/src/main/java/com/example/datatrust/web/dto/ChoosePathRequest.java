package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 原生选择对话框的请求参数。 */
@Schema(description = "原生选择对话框的可选参数；整个请求体可省略")
public record ChoosePathRequest(
        @Schema(description = "对话框标题", example = "选择数据目录")
        String title,
        @Schema(description = "初始目录；不是已存在目录时忽略", example = "C:/work/etl-repo")
        String initialDir,
        @Schema(description = "文件类型过滤串（仅 choose-file 使用，WinForms 格式，如 \"JSON 文件 (*.json)|*.json|所有文件 (*.*)|*.*\"）；缺省为 All files (*.*)|*.*",
                example = "SQLite (*.sqlite)|*.sqlite|所有文件 (*.*)|*.*")
        String filter
) {
}

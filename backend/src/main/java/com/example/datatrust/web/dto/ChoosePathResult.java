package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 原生选择对话框的结果；用户取消时 {@code selected=false} 且 {@code path} 省略。 */
@Schema(description = "原生选择对话框的结果")
public record ChoosePathResult(
        @Schema(description = "用户是否选中了路径；取消为 false", example = "true")
        boolean selected,
        @Schema(description = "选中的绝对路径；用户取消时省略", example = "C:/work/etl-repo")
        String path
) {
}

package com.example.datatrust.web.dto;

/** 原生选择对话框的结果；用户取消时 {@code selected=false} 且 {@code path} 省略。 */
public record ChoosePathResult(boolean selected, String path) {
}

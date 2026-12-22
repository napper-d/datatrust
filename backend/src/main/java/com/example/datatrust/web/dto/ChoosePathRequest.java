package com.example.datatrust.web.dto;

/** 原生选择对话框的请求参数。 */
public record ChoosePathRequest(String title, String initialDir, String filter) {
}

package com.example.datatrust.web.dto;

/** 在系统文件管理器中打开目录的结果。 */
public record OpenDirectoryResult(boolean opened, String path) {
}

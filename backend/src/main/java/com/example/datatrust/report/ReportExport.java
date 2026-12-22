package com.example.datatrust.report;

import java.time.Instant;

/**
 * 一次报告导出的结果：正文与下载所需的元信息。
 */
public record ReportExport(
        String format,
        String contentType,
        String filename,
        String content,
        Instant generatedAt
) {
}

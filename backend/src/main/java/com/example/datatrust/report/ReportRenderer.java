package com.example.datatrust.report;

/**
 * 报告格式 SPI：新增格式只需实现该接口并注册为 Spring Bean。
 */
public interface ReportRenderer {

    /** 稳定的格式标识，也是 {@code report.format} 与查询参数 {@code format} 的取值。 */
    String format();

    /** 渲染一次运行的完整报告文本。 */
    String render(ReportModel model);
}

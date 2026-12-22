package com.example.datatrust.report;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.stereotype.Component;

/**
 * 机器可读的 JSON 报告。字段顺序与 {@link ReportModel} 一致，输出 UTF-8 文本。
 */
@Component
public class JsonReportRenderer implements ReportRenderer {

    private final ObjectMapper json;

    public JsonReportRenderer(ObjectMapper json) {
        // 报告里时间统一写成 ISO-8601 字符串，不依赖调用方 ObjectMapper 的日期配置
        this.json = json.copy().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    @Override
    public String format() {
        return "json";
    }

    @Override
    public String render(ReportModel model) {
        try {
            return json.writerWithDefaultPrettyPrinter().writeValueAsString(model) + "\n";
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("报告 JSON 渲染失败", ex);
        }
    }
}

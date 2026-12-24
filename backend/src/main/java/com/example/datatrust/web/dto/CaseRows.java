package com.example.datatrust.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** One page from the current reference file or one recorded query result, never a re-execution. */
@Schema(description = "结果对比的行数据分页：读取当前参考答案文件或一条已记录查询结果，不重新执行查询")
public record CaseRows(
        @Schema(description = "用例 ID，如 B01", example = "B01")
        String caseId,
        @Schema(description = "数据来源：golden（参考答案文件）或实现项对应的引擎名", example = "golden")
        String source,
        @Schema(description = "参考答案版本（golden 时给出），如 20261202-sample", example = "20261202-sample")
        String goldenVersion,
        @Schema(description = "列名列表", example = "[\"year\",\"entity_count\"]")
        List<String> columns,
        @Schema(description = "当前页的行数据，每行按 columns 顺序排列", example = "[[1900,12],[1901,15]]")
        List<List<Object>> rows,
        @Schema(description = "总行数（截断前）", example = "2")
        int total,
        @Schema(description = "本页起始偏移（从 0 开始）", example = "0")
        int offset,
        @Schema(description = "数据是否因 maxRows 限制被截断", example = "false")
        boolean truncated
) {
}

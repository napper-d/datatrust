package com.example.datatrust.web.dto;

import java.util.List;

/** One page from the current reference file or one recorded query result, never a re-execution. */
public record CaseRows(
        String caseId,
        String source,
        String goldenVersion,
        List<String> columns,
        List<List<Object>> rows,
        int total,
        int offset,
        boolean truncated
) {
}

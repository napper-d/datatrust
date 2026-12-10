package com.example.datatrust.compare;

import java.util.List;

/**
 * 可定位的差异结果。
 *
 * @param missing      期望有、实际没有的行
 * @param extra        实际有、期望没有的行
 * @param mismatched   键相同但字段值不一致
 * @param expectedRows 期望行数
 * @param actualRows   实际行数
 */
public record Diff(
        List<RowDiff> missing,
        List<RowDiff> extra,
        List<FieldDiff> mismatched,
        Integer expectedRows,
        Integer actualRows
) {

    public Diff {
        missing = missing == null ? List.of() : List.copyOf(missing);
        extra = extra == null ? List.of() : List.copyOf(extra);
        mismatched = mismatched == null ? List.of() : List.copyOf(mismatched);
    }

    public boolean isEmpty() {
        return missing.isEmpty() && extra.isEmpty() && mismatched.isEmpty();
    }
}

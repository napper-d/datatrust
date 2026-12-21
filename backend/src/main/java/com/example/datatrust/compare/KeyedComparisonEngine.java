package com.example.datatrust.compare;

import java.util.List;

/** 用例声明了行标识时提供额外的定位信息，原有调用者仍可直接比较多重集。 */
public interface KeyedComparisonEngine extends ComparisonEngine {
    ComparisonOutcome compare(ComparisonInput input, List<String> keyColumns);

    @Override
    default ComparisonOutcome compare(ComparisonInput input) {
        return compare(input, List.of());
    }
}

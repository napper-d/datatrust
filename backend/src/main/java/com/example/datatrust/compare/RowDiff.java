package com.example.datatrust.compare;

import java.util.List;

/**
 * 一行差异及其出现次数。多重集比较下，同一行可能出现多次。
 *
 * @param row   归一化前的原始行，便于定位
 * @param count 出现次数
 */
public record RowDiff(List<Object> row, int count) {
}

package com.example.datatrust.compare;

/**
 * 字段级不一致。
 *
 * @param rowIndex 在归一化排序后的行号（从 0 开始），用于前端定位
 * @param column   列名
 * @param expected 期望值
 * @param actual   实际值
 */
public record FieldDiff(int rowIndex, String column, Object expected, Object actual) {
}

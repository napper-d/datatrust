package com.example.datatrust.compare;

/**
 * 一致性比较引擎。M2 的实现入口；M1 的组装层只依赖本接口。
 *
 * <p>纯函数：不访问数据库、不修改输入。同一输入必须得到同一输出。
 */
public interface ComparisonEngine {

    ComparisonOutcome compare(ComparisonInput input);
}

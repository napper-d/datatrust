package com.example.datatrust.lineage;

/**
 * 血缘与影响分析。M4 的实现入口；M1 的覆盖页只依赖本接口。
 *
 * <p>语义：
 * <ul>
 *   <li>{@code nodeKey} 形如 {@code contract:B05}、{@code table:product}。</li>
 *   <li>影响分析只向下游走；有环时去重，不重复访问。</li>
 *   <li>{@code maxDepth} 默认 6，超过置 {@code truncated=true}。</li>
 *   <li>表是背景输入，不作为证据链主方向。</li>
 * </ul>
 */
public interface LineageService {

    CoverageMatrix coverage(long suiteId);

    ImpactResult impact(String nodeKey, int maxDepth);

    String toMermaid(long suiteId);
}

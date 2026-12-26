-- DataTrust · M3 Hive 查询实现（Spark SQL；{name} 为参数占位符，由 HiveQueryExecutor 按类型渲染）
-- B13 非电影数据量
-- 口径：分母是全部商品，保留 movie 组；占比保留四位小数；按商品数降序、类别升序。
SELECT
  v8_class,
  COUNT(*) AS product_count,
  ROUND(COUNT(*) / SUM(COUNT(*)) OVER (), 4) AS share
FROM movie_dw.product
GROUP BY v8_class
ORDER BY product_count DESC, v8_class ASC

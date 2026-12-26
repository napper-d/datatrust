-- DataTrust · M3 Hive 查询实现（Spark SQL；{name} 为参数占位符，由 HiveQueryExecutor 按类型渲染）
-- B14 系列溯源（汇总契约：单行 9 个标量列；另验 golden/B14.series.json）
-- 口径：标题按大小写不敏感的子串匹配（与 DataTrust 的 B14 汇总契约一致）；
--       entity_count/product_count/review_count 为全部命中影片的合计；
--       first_* 为首部影片（年份未知排最后，按年份、标题、entity_id 升序）；
--       version_count 取 entity.size。
WITH films AS (
  SELECT
    e.entity_id AS entity_id,
    e.display_title AS display_title,
    e.year AS year,
    e.size AS version_count,
    COUNT(DISTINCT ep.asin) AS product_count,
    COUNT(r.review_id) AS review_count
  FROM movie_dw.entity AS e
  LEFT JOIN movie_dw.entity_product AS ep
    ON ep.entity_id = e.entity_id
  LEFT JOIN movie_dw.review AS r
    ON r.asin = ep.asin
  WHERE e.display_title IS NOT NULL
    AND instr(lower(e.display_title), lower({keyword})) > 0
  GROUP BY e.entity_id, e.display_title, e.year, e.size
),
totals AS (
  SELECT
    COUNT(*) AS entity_count,
    COALESCE(SUM(product_count), 0) AS product_count,
    COALESCE(SUM(review_count), 0) AS review_count
  FROM films
),
first_film AS (
  SELECT *
  FROM films
  ORDER BY year ASC NULLS LAST, display_title ASC, entity_id ASC
  LIMIT 1
)
SELECT
  t.entity_count,
  t.product_count,
  t.review_count,
  f.entity_id AS first_entity_id,
  f.display_title AS first_title,
  f.year AS first_year,
  f.version_count AS first_version_count,
  f.product_count AS first_product_count,
  f.review_count AS first_review_count
FROM totals AS t
LEFT JOIN first_film AS f
  ON 1 = 1

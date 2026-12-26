-- DataTrust · M3 Hive 查询实现（Spark SQL；{name} 为参数占位符，由 HiveQueryExecutor 按类型渲染）
-- S03 正面评价占比
-- 口径：评论数 >= 5 的实体，评分 >= 4 记为正面；可按类型过滤（genre_id 为空不过滤）；
--       占比保留四位小数，按占比、评论数降序，再按 entity_id 升序。
WITH scores AS (
  SELECT
    e.entity_id AS entity_id,
    e.display_title AS display_title,
    COUNT(*) AS review_count,
    SUM(CASE WHEN r.rating >= 4 THEN 1 ELSE 0 END) AS positive_count
  FROM movie_dw.entity AS e
  JOIN movie_dw.entity_product AS ep
    ON ep.entity_id = e.entity_id
  JOIN movie_dw.review AS r
    ON r.asin = ep.asin
  LEFT JOIN movie_dw.entity_genre AS g
    ON g.entity_id = e.entity_id
   AND g.genre_id = {genre_id}
   AND g.source = 'imdb'
  WHERE e.year BETWEEN {year_from} AND {year_to}
    AND ({genre_id} IS NULL OR g.genre_id IS NOT NULL)
  GROUP BY e.entity_id, e.display_title
  HAVING COUNT(*) >= 5
)
SELECT
  entity_id,
  display_title,
  review_count,
  positive_count,
  ROUND(positive_count / review_count, 4) AS positive_ratio
FROM scores
ORDER BY positive_ratio DESC, review_count DESC, entity_id ASC
LIMIT {top_n}

-- DataTrust · M3 Hive 查询实现（Spark SQL；{name} 为参数占位符，由 HiveQueryExecutor 按类型渲染）
-- B12 类型 + 年代统计
-- 口径：仅 IMDb 类型；左连接保留没有评论的电影，均分按评论而非电影加权；按年份升序。
SELECT
  e.year AS year,
  COUNT(DISTINCT e.entity_id) AS entity_count,
  COUNT(r.review_id) AS review_count,
  ROUND(AVG(r.rating), 3) AS avg_rating
FROM movie_dw.entity AS e
JOIN movie_dw.entity_genre AS g
  ON e.entity_id = g.entity_id
LEFT JOIN movie_dw.entity_product AS ep
  ON e.entity_id = ep.entity_id
LEFT JOIN movie_dw.review AS r
  ON ep.asin = r.asin
WHERE g.genre_id = {genre_id}
  AND g.source = 'imdb'
  AND e.year BETWEEN {year_from} AND {year_to}
GROUP BY e.year
ORDER BY e.year

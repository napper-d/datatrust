-- DataTrust · M3 Hive 查询实现（Spark SQL；{name} 为参数占位符，由 HiveQueryExecutor 按类型渲染）
-- S02 类型内演员组合
-- 口径：指定类型（imdb 来源）的电影内，两位演员搭档的影片数与评论数；
--       strict=true 时演员边只取 IMDb 支撑；
--       按评论数、影片数降序，再按人物 ID 升序。
WITH films AS (
  SELECT
    g.entity_id AS entity_id,
    COUNT(r.review_id) AS reviews
  FROM movie_dw.entity_genre AS g
  JOIN movie_dw.entity_product AS ep
    ON ep.entity_id = g.entity_id
  LEFT JOIN movie_dw.review AS r
    ON ep.asin = r.asin
  WHERE g.source = 'imdb'
    AND g.genre_id = {genre_id}
  GROUP BY g.entity_id
),
credits AS (
  SELECT entity_id, person_id
  FROM movie_dw.entity_person
  WHERE role = 'actor'
    AND (NOT {strict} OR sources IN ('imdb', 'imdb,page'))
),
ranked AS (
  SELECT
    a.person_id AS ida,
    b.person_id AS idb,
    COUNT(*) AS entity_count,
    SUM(f.reviews) AS review_count
  FROM films AS f
  JOIN credits AS a
    ON a.entity_id = f.entity_id
  JOIN credits AS b
    ON b.entity_id = f.entity_id
   AND a.person_id < b.person_id
  GROUP BY a.person_id, b.person_id
  ORDER BY review_count DESC, entity_count DESC, ida ASC, idb ASC
  LIMIT {top_n}
)
SELECT
  pa.person_id AS person1_id,
  pa.name AS person1_name,
  pb.person_id AS person2_id,
  pb.name AS person2_name,
  t.entity_count,
  t.review_count
FROM ranked AS t
JOIN movie_dw.person AS pa
  ON pa.person_id = t.ida
JOIN movie_dw.person AS pb
  ON pb.person_id = t.idb
ORDER BY t.review_count DESC, t.entity_count DESC, t.ida ASC, t.idb ASC

-- DataTrust · M3 Hive 查询实现（Spark SQL；{name} 为参数占位符，由 HiveQueryExecutor 按类型渲染）
-- S01 实体全景
-- 口径：entity_id 或 tconst 二选一（tconst 为空时按 entity_id）；
--       genres 只取 imdb 来源、按 genre_id 升序；directors 按 person_id 升序；
--       cast 按 ordering 数字升序（空值排后）再按 person_id；
--       三个数组输出紧凑 JSON 文本（to_json 无空格）。
WITH target AS (
  SELECT *
  FROM movie_dw.entity
  WHERE ({tconst} IS NOT NULL AND tconst = {tconst})
     OR ({tconst} IS NULL AND entity_id = {entity_id})
),
reviews AS (
  SELECT
    ep.entity_id AS entity_id,
    COUNT(*) AS review_count,
    ROUND(AVG(r.rating), 3) AS avg_rating
  FROM target AS t
  JOIN movie_dw.entity_product AS ep
    ON t.entity_id = ep.entity_id
  JOIN movie_dw.review AS r
    ON ep.asin = r.asin
  GROUP BY ep.entity_id
),
genres AS (
  SELECT
    a.entity_id AS entity_id,
    to_json(transform(
      sort_array(collect_list(struct(g.genre_id, g.name_zh AS label))),
      x -> x.label
    )) AS names
  FROM movie_dw.entity_genre AS a
  JOIN movie_dw.genre_dim AS g
    ON g.genre_id = a.genre_id
  WHERE a.source = 'imdb'
    AND a.entity_id IN (SELECT entity_id FROM target)
  GROUP BY a.entity_id
),
directors AS (
  SELECT
    a.entity_id AS entity_id,
    to_json(transform(
      sort_array(collect_list(struct(p.person_id, p.name AS label))),
      x -> x.label
    )) AS names
  FROM movie_dw.entity_person AS a
  JOIN movie_dw.person AS p
    ON p.person_id = a.person_id
  WHERE a.role = 'director'
    AND a.entity_id IN (SELECT entity_id FROM target)
  GROUP BY a.entity_id
),
actors AS (
  SELECT
    a.entity_id AS entity_id,
    to_json(transform(
      sort_array(collect_list(struct(
        coalesce(try_cast(a.ordering AS INT), 2147483647) AS pos,
        p.person_id AS person_id,
        p.name AS label
      ))),
      x -> x.label
    )) AS names
  FROM movie_dw.entity_person AS a
  JOIN movie_dw.person AS p
    ON p.person_id = a.person_id
  WHERE a.role = 'actor'
    AND a.entity_id IN (SELECT entity_id FROM target)
  GROUP BY a.entity_id
)
SELECT
  t.entity_id,
  t.display_title,
  t.year,
  t.runtime_minutes,
  t.imdb_title_type,
  COALESCE(g.names, '[]') AS genres,
  COALESCE(d.names, '[]') AS directors,
  COALESCE(a.names, '[]') AS cast,
  COALESCE(r.review_count, 0) AS review_count,
  r.avg_rating
FROM target AS t
LEFT JOIN reviews AS r
  ON r.entity_id = t.entity_id
LEFT JOIN genres AS g
  ON g.entity_id = t.entity_id
LEFT JOIN directors AS d
  ON d.entity_id = t.entity_id
LEFT JOIN actors AS a
  ON a.entity_id = t.entity_id
ORDER BY t.entity_id ASC

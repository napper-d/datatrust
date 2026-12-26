-- DataTrust · M3 Hive 查询实现（Spark SQL；{name} 为参数占位符，由 HiveQueryExecutor 按类型渲染）
-- B10 导演—演员合作 TopN
-- 口径：同一实体下 role='director' 与 role='actor' 组成一对（排除同一人）；
--       strict=true 时双方都只取 IMDb 支撑的边；
--       按合作数降序，同数按 director_id、actor_id 升序。
SELECT
  d.person_id AS director_id,
  p.name AS director_name,
  a.person_id AS actor_id,
  b.name AS actor_name,
  COUNT(*) AS collaboration_count
FROM movie_dw.entity_person AS d
JOIN movie_dw.entity_person AS a
  ON d.entity_id = a.entity_id
 AND d.person_id <> a.person_id
JOIN movie_dw.person AS p
  ON p.person_id = d.person_id
JOIN movie_dw.person AS b
  ON b.person_id = a.person_id
WHERE d.role = 'director'
  AND a.role = 'actor'
  AND (NOT {strict} OR (d.sources IN ('imdb', 'imdb,page') AND a.sources IN ('imdb', 'imdb,page')))
GROUP BY d.person_id, p.name, a.person_id, b.name
HAVING COUNT(*) >= {min_collaborations}
ORDER BY collaboration_count DESC, director_id ASC, actor_id ASC
LIMIT {top_n}

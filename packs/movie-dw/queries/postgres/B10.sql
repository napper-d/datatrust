-- B10 | M2 | golden/B10.json
-- 导演—演员合作 TopN：同一实体下 role='director' 与 role='actor' 组成一对；
-- strict=true 时双方都只取 IMDb 支撑的边；按合作数降序，同数按 ID 升序。
SELECT d.person_id AS director_id, p.name AS director_name,
       a.person_id AS actor_id, b.name AS actor_name,
       count(*) AS collaboration_count
FROM public.entity_person d
JOIN public.entity_person a
  ON d.entity_id = a.entity_id AND d.person_id <> a.person_id
JOIN public.person p ON p.person_id = d.person_id
JOIN public.person b ON b.person_id = a.person_id
WHERE d.role = 'director' AND a.role = 'actor'
  AND (NOT :strict OR (d.sources IN ('imdb', 'imdb,page') AND a.sources IN ('imdb', 'imdb,page')))
GROUP BY d.person_id, p.name, a.person_id, b.name
HAVING count(*) >= :min_collaborations
ORDER BY collaboration_count DESC, d.person_id COLLATE "C", a.person_id COLLATE "C"
LIMIT :top_n;

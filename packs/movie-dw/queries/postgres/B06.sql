-- B06 | M2 | golden/B06.json
-- 按姓名查询，优先保留全部精确命中，仅当无精确命中时使用 name_key。
WITH candidates AS (
    SELECT person_id, name, name = :person_name AS exact_match
    FROM public.person
    WHERE name = :person_name OR name_key = lower(:person_name)
), chosen AS (
    SELECT person_id, name FROM candidates
    WHERE exact_match OR NOT EXISTS (SELECT 1 FROM candidates WHERE exact_match)
)
SELECT p.person_id, p.name, count(DISTINCT ep.entity_id) AS directed_count
FROM chosen p
JOIN public.entity_person ep USING (person_id)
WHERE ep.role = 'director'
  AND (NOT :strict OR ep.sources IN ('imdb', 'imdb,page'))
GROUP BY p.person_id, p.name
ORDER BY directed_count DESC, p.person_id COLLATE "C";

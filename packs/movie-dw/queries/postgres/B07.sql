-- B07 | M2 | golden/B07.json
-- 同名演员分开计数。纯数字且数值不超过 5 的排序才计为主演，允许前导零。
WITH candidates AS (
    SELECT person_id, name, name = :person_name AS exact_match
    FROM public.person
    WHERE name = :person_name OR name_key = lower(:person_name)
), chosen AS (
    SELECT person_id, name FROM candidates
    WHERE exact_match OR NOT EXISTS (SELECT 1 FROM candidates WHERE exact_match)
)
SELECT p.person_id, p.name, count(DISTINCT ep.entity_id) AS acted_count,
       count(DISTINCT ep.entity_id) FILTER (WHERE ep.ordering ~ '^0*[0-5]$') AS lead_count
FROM chosen p
JOIN public.entity_person ep USING (person_id)
WHERE ep.role = 'actor'
  AND (NOT :strict OR ep.sources IN ('imdb', 'imdb,page'))
GROUP BY p.person_id, p.name
ORDER BY acted_count DESC, p.person_id COLLATE "C";

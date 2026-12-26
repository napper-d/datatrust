-- S01 | M2 | golden/S01.json
-- 实体全景：entity_id 或 tconst 二选一（tconst 为空时按 entity_id）。
-- genres 只取 imdb 来源、按 genre_id 升序；directors 按 person_id 升序；
-- cast 按 ordering 数字升序（空值排后）再按 person_id；三个数组输出紧凑 JSON 文本。
WITH target AS (
    SELECT * FROM public.entity
    WHERE (CAST(:tconst AS text) IS NOT NULL AND tconst = CAST(:tconst AS text))
       OR (CAST(:tconst AS text) IS NULL AND entity_id = :entity_id)
),
reviews AS (
    SELECT ep.entity_id, count(*) AS review_count,
           round(avg(r.rating)::numeric, 3) AS avg_rating
    FROM target t
    JOIN public.entity_product ep ON t.entity_id = ep.entity_id
    JOIN public.review r ON ep.asin = r.asin
    GROUP BY ep.entity_id
),
genres AS (
    SELECT a.entity_id,
           '[' || string_agg(to_json(g.name_zh)::text, ',' ORDER BY g.genre_id COLLATE "C") || ']' AS names
    FROM public.entity_genre a
    JOIN public.genre_dim g ON g.genre_id = a.genre_id
    WHERE a.source = 'imdb'
      AND a.entity_id IN (SELECT entity_id FROM target)
    GROUP BY a.entity_id
),
directors AS (
    SELECT a.entity_id,
           '[' || string_agg(to_json(p.name)::text, ',' ORDER BY p.person_id COLLATE "C") || ']' AS names
    FROM public.entity_person a
    JOIN public.person p ON p.person_id = a.person_id
    WHERE a.role = 'director'
      AND a.entity_id IN (SELECT entity_id FROM target)
    GROUP BY a.entity_id
),
actors AS (
    SELECT a.entity_id,
           '[' || string_agg(
                     to_json(p.name)::text, ','
                     ORDER BY CASE WHEN a.ordering ~ '^[0-9]+$' THEN a.ordering::int END NULLS LAST,
                              p.person_id COLLATE "C"
                 ) || ']' AS names
    FROM public.entity_person a
    JOIN public.person p ON p.person_id = a.person_id
    WHERE a.role = 'actor'
      AND a.entity_id IN (SELECT entity_id FROM target)
    GROUP BY a.entity_id
)
SELECT t.entity_id, t.display_title, t.year, t.runtime_minutes, t.imdb_title_type,
       coalesce(g.names, '[]') AS genres,
       coalesce(d.names, '[]') AS directors,
       coalesce(a.names, '[]') AS cast,
       coalesce(r.review_count, 0) AS review_count,
       r.avg_rating
FROM target t
LEFT JOIN reviews r ON r.entity_id = t.entity_id
LEFT JOIN genres g ON g.entity_id = t.entity_id
LEFT JOIN directors d ON d.entity_id = t.entity_id
LEFT JOIN actors a ON a.entity_id = t.entity_id
ORDER BY t.entity_id COLLATE "C";

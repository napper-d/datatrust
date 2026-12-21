-- B08 | M2 | golden/B08.json
-- 当前契约统计所有类型。派生表已按类型和实体去重，严格模式仅统计 IMDb 来源。
WITH counts AS (
    SELECT genre_id, CASE WHEN :strict THEN imdb_entity_count ELSE covered_entity_count END AS entity_count
    FROM public.genre_entity_count
)
SELECT c.genre_id, g.name_zh, c.entity_count
FROM counts c
JOIN public.genre_dim g USING (genre_id)
WHERE c.entity_count > 0
ORDER BY c.entity_count DESC, c.genre_id COLLATE "C";

-- S03 | M2 | golden/S03.json
-- 正面评价占比：评论数 >= 5 的实体，评分 >= 4 记为正面；可按类型过滤（genre_id 为空不过滤）；
-- 占比保留四位小数，按占比、评论数降序，再按 entity_id 升序。
WITH scores AS (
    SELECT e.entity_id, e.display_title, count(*) AS review_count,
           sum(CASE WHEN r.rating >= 4 THEN 1 ELSE 0 END) AS positive_count
    FROM public.entity e
    JOIN public.entity_product ep ON ep.entity_id = e.entity_id
    JOIN public.review r ON r.asin = ep.asin
    LEFT JOIN public.entity_genre g ON g.entity_id = e.entity_id
      AND g.genre_id = :genre_id AND g.source = 'imdb'
    WHERE e.year BETWEEN :year_from AND :year_to
      AND (CAST(:genre_id AS text) IS NULL OR g.genre_id IS NOT NULL)
    GROUP BY e.entity_id, e.display_title
    HAVING count(*) >= 5
)
SELECT entity_id, display_title, review_count, positive_count,
       round(1.0 * positive_count / review_count, 4) AS positive_ratio
FROM scores
ORDER BY positive_ratio DESC, review_count DESC, entity_id COLLATE "C"
LIMIT :top_n;

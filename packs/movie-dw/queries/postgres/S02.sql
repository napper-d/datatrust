-- S02 | M2 | golden/S02.json
-- 类型内演员组合：指定类型（imdb 来源）的电影内，两位演员搭档的影片数与评论数；
-- strict=true 时演员边只取 IMDb 支撑；按评论数、影片数降序，再按人物 ID 升序。
WITH films AS (
    SELECT g.entity_id, count(r.review_id) AS reviews
    FROM public.entity_genre g
    JOIN public.entity_product ep ON ep.entity_id = g.entity_id
    LEFT JOIN public.review r ON ep.asin = r.asin
    WHERE g.source = 'imdb' AND g.genre_id = :genre_id
    GROUP BY g.entity_id
),
credits AS (
    SELECT entity_id, person_id FROM public.entity_person
    WHERE role = 'actor'
      AND (NOT :strict OR sources IN ('imdb', 'imdb,page'))
),
ranked AS (
    SELECT a.person_id AS ida, b.person_id AS idb,
           count(*) AS entity_count, sum(f.reviews)::bigint AS review_count
    FROM films f
    JOIN credits a ON a.entity_id = f.entity_id
    JOIN credits b ON b.entity_id = f.entity_id AND a.person_id < b.person_id
    GROUP BY a.person_id, b.person_id
    ORDER BY review_count DESC, entity_count DESC, a.person_id COLLATE "C", b.person_id COLLATE "C"
    LIMIT :top_n
)
SELECT pa.person_id AS person1_id, pa.name AS person1_name,
       pb.person_id AS person2_id, pb.name AS person2_name,
       t.entity_count, t.review_count
FROM ranked t
JOIN public.person pa ON pa.person_id = t.ida
JOIN public.person pb ON pb.person_id = t.idb
ORDER BY t.review_count DESC, t.entity_count DESC, t.ida COLLATE "C", t.idb COLLATE "C";

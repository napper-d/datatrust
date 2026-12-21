-- B14 | M2 | golden/B14.json
-- 另验 golden/B14.series.json。只返回一行汇总及首部影片，年份未知的排在最后。
WITH films AS (
    SELECT e.entity_id, e.display_title, e.year, e.size AS version_count,
           count(DISTINCT ep.asin) AS product_count, count(r.review_id) AS review_count
    FROM public.entity e
    LEFT JOIN public.entity_product ep ON ep.entity_id = e.entity_id
    LEFT JOIN public.review r ON r.asin = ep.asin
    WHERE strpos(lower(e.display_title), lower(:keyword)) > 0
    GROUP BY e.entity_id
), totals AS (
    SELECT count(*) AS entity_count, coalesce(sum(product_count), 0) AS product_count,
           coalesce(sum(review_count), 0) AS review_count
    FROM films
), first_film AS (
    SELECT * FROM films
    ORDER BY year NULLS LAST, display_title COLLATE "C", entity_id COLLATE "C"
    LIMIT 1
)
SELECT t.entity_count, t.product_count, t.review_count,
       f.entity_id AS first_entity_id, f.display_title AS first_title, f.year AS first_year,
       f.version_count AS first_version_count, f.product_count AS first_product_count,
       f.review_count AS first_review_count
FROM totals t LEFT JOIN first_film f ON true;

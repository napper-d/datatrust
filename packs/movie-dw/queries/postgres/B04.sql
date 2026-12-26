-- B04 | M2 | golden/B04.json
-- 周几评论量：只统计 movie 商品；固定 7 行（周一=1 … 周日=7）；无评论补 0。
WITH counts AS (
    SELECT extract(isodow FROM r.review_date::date) AS n, count(*) AS reviews
    FROM public.review r
    JOIN public.product p ON p.asin = r.asin
    WHERE p.v8_class = 'movie'
      AND extract(year FROM r.review_date::date) BETWEEN :year_from AND :year_to
    GROUP BY 1
)
SELECT i AS weekday, coalesce(reviews, 0) AS review_count
FROM generate_series(1, 7) i
LEFT JOIN counts ON i = n
ORDER BY i;

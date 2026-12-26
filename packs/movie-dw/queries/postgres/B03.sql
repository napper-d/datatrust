-- B03 | M2 | golden/B03.json（变体 golden/B03.quarter.json）
-- 月度/季度评论量：只统计 movie 商品；无评论的期间补 0；按期间升序。
WITH counts AS (
    SELECT CASE WHEN :granularity = 'month'
                THEN extract(month FROM r.review_date::date)
                ELSE extract(quarter FROM r.review_date::date) END AS n,
           count(*) AS reviews
    FROM public.review r
    JOIN public.product p ON r.asin = p.asin
    WHERE p.v8_class = 'movie'
      AND extract(year FROM r.review_date::date) = :year
    GROUP BY 1
)
SELECT CAST(:year AS text) || '-' ||
       CASE WHEN :granularity = 'month' THEN lpad(i::text, 2, '0') ELSE 'Q' || i END AS period,
       coalesce(reviews, 0) AS review_count
FROM generate_series(1, CASE WHEN :granularity = 'month' THEN 12 ELSE 4 END) i
LEFT JOIN counts ON i = n
ORDER BY i;

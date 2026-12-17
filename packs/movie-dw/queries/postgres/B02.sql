-- B02 | M2 | golden/B02.json
-- 装载时按电影商品的评论日期汇总。均分只使用有评分的评论，计数保留全部评论。
SELECT year, review_count,
       round(rating_sum / nullif(rated_count, 0), 3) AS avg_rating
FROM public.movie_review_year
WHERE year BETWEEN :year_from AND :year_to
ORDER BY year;

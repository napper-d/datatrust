-- B12 | M2 | golden/B12.json
-- 仅使用 IMDb 类型。左连接保留没有评论的电影，均分按评论而非电影加权。
SELECT e.year, count(DISTINCT e.entity_id) AS entity_count,
       count(r.review_id) AS review_count, round(avg(r.rating::numeric), 3) AS avg_rating
FROM public.entity_genre g
JOIN public.entity e USING (entity_id)
LEFT JOIN public.entity_product ep USING (entity_id)
LEFT JOIN public.review r USING (asin)
WHERE g.genre_id = :genre_id AND g.source = 'imdb'
  AND e.year BETWEEN :year_from AND :year_to
GROUP BY e.year
ORDER BY e.year;

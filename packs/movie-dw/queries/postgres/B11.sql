-- B11 | M2 | golden/B11.json
-- 使用按实体汇总的评论表，以未舍入的均分筛选和排序，最后保留三位小数。
SELECT e.entity_id, e.display_title, e.year, s.review_count,
       round(s.avg_rating_raw, 3) AS avg_rating
FROM public.entity_review_score s
JOIN public.entity e USING (entity_id)
WHERE s.review_count >= :min_reviews AND s.avg_rating_raw >= :min_rating
ORDER BY s.avg_rating_raw DESC, s.review_count DESC, s.entity_id COLLATE "C"
LIMIT :top_n;

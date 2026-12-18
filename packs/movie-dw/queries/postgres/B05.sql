-- B05 | M2 | golden/B05.json
-- 按字面子串匹配，% 与 _ 不是通配符。评论连接可能重复商品，按 asin 去重。
SELECT e.entity_id, e.display_title, e.year, e.size AS version_count,
       count(DISTINCT ep.asin) AS product_count, count(r.review_id) AS review_count
FROM public.entity e
LEFT JOIN public.entity_product ep ON ep.entity_id = e.entity_id
LEFT JOIN public.review r ON r.asin = ep.asin
WHERE strpos(lower(e.display_title), lower(:keyword)) > 0
GROUP BY e.entity_id
ORDER BY review_count DESC, product_count DESC, e.entity_id COLLATE "C"
LIMIT :limit;

-- B13 | M2 | golden/B13.json
-- 分母是所有商品，保留 movie 组。占比保留四位小数。
SELECT v8_class, count(*) AS product_count,
       round(count(*) / sum(count(*)) OVER (), 4) AS share
FROM public.product
GROUP BY v8_class
ORDER BY product_count DESC, v8_class COLLATE "C" NULLS FIRST;

-- movie_dw_sample 派生表重算（基础表导入后执行）。
-- B02 / B08 / B11 依赖这三张派生表；与 scripts/load_sample_pg.py 早期内嵌 SQL 等价。
INSERT INTO public.entity_review_score (entity_id, review_count, avg_rating_raw)
SELECT ep.entity_id, COUNT(*), AVG(r.rating::numeric)
FROM public.entity_product AS ep
JOIN public.review AS r ON r.asin = ep.asin
GROUP BY ep.entity_id;

INSERT INTO public.movie_review_year (year, review_count, rated_count, rating_sum)
SELECT EXTRACT(YEAR FROM r.review_date::date)::integer,
       COUNT(*),
       COUNT(r.rating),
       SUM(r.rating::numeric)
FROM public.review AS r
JOIN public.product AS p ON p.asin = r.asin
WHERE p.v8_class = 'movie' AND r.review_date IS NOT NULL
GROUP BY 1;

INSERT INTO public.genre_entity_count (genre_id, imdb_entity_count, covered_entity_count)
SELECT genre_id,
       COUNT(*) FILTER (WHERE has_imdb),
       COUNT(*)
FROM (
    SELECT genre_id, entity_id, BOOL_OR(source = 'imdb') AS has_imdb
    FROM public.entity_genre
    GROUP BY genre_id, entity_id
) AS distinct_pairs
GROUP BY genre_id;

ANALYZE;

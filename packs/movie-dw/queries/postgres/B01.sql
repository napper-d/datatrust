-- B01 | M2 | golden/B01.json
-- 每部电影在 entity 中只有一行，年份范围包含两端，未知年份不参与统计。
SELECT year, count(*) AS entity_count
FROM public.entity
WHERE year BETWEEN :year_from AND :year_to
GROUP BY year
ORDER BY year;

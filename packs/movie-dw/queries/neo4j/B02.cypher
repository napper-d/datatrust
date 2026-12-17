// B02 | M4 | golden/B02.json | Neo4j 5.26, read-only movie sample
MATCH (:Reviewer)-[r:REVIEWED]->(:Product {v8_class: 'movie'})
WITH toInteger(left(r.review_date, 4)) AS year, r.rating AS score
WHERE year >= $year_from AND year <= $year_to
RETURN year, count(*) AS review_count, CASE WHEN count(score) > 0 THEN round(sum(score) * 1.0 / count(score), 3, 'HALF_UP') END AS avg_rating
ORDER BY year

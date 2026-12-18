// B11 | M4 | golden/B11.json | Neo4j 5.26, read-only movie sample
MATCH (m:Entity)<-[:BELONGS_TO]-(:Product)<-[r:REVIEWED]-()
WITH m, count(*) AS review_count, sum(r.rating) AS total, count(r.rating) AS rated
WHERE review_count >= $min_reviews AND rated > 0 AND total >= $min_rating * rated
WITH m, review_count, total * 1.0 / rated AS score
ORDER BY score DESC, review_count DESC, m.entity_id LIMIT $top_n
RETURN m.entity_id AS entity_id, m.display_title AS display_title, m.year AS year,
       review_count, round(score, 3, 'HALF_UP') AS avg_rating

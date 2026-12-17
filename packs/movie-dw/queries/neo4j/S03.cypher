// S03 | M4 | golden/S03.json | Neo4j 5.26, read-only movie sample
MATCH (m:Entity)<-[:BELONGS_TO]-(:Product)<-[r:REVIEWED]-()
WHERE m.year >= $year_from AND m.year <= $year_to
  AND ($genre_id IS NULL OR EXISTS { (m)-[:HAS_GENRE {source: 'imdb'}]->(:Genre {genre_id: $genre_id}) })
WITH m, count(r) AS review_count, count(CASE WHEN r.rating >= 4 THEN 1 END) AS positive_count
WHERE review_count >= 5
RETURN m.entity_id AS entity_id, m.display_title AS display_title, review_count, positive_count,
       round(positive_count * 1.0 / review_count, 4, 'HALF_UP') AS positive_ratio
ORDER BY positive_ratio DESC, review_count DESC, entity_id
LIMIT $top_n

// S02 | M4 | golden/S02.json | Neo4j 5.26, read-only movie sample
MATCH (:Genre {genre_id: $genre_id})<-[:HAS_GENRE {source: 'imdb'}]-(m:Entity)
WITH DISTINCT m
WITH m, COUNT { (m)<-[:BELONGS_TO]-(:Product)<-[:REVIEWED]-() } AS reviews
MATCH (a:Person)-[x:ACTED_IN]->(m)<-[y:ACTED_IN]-(b:Person)
WHERE a.person_id < b.person_id
  AND (NOT $strict OR all(c IN [x,y] WHERE c.sources IN ['imdb', 'imdb,page']))
WITH DISTINCT a, b, m, reviews
WITH a, b, count(*) AS entity_count, sum(reviews) AS review_count
ORDER BY review_count DESC, entity_count DESC, a.person_id, b.person_id LIMIT $top_n
RETURN a.person_id AS person1_id, a.name AS person1_name,
       b.person_id AS person2_id, b.name AS person2_name, entity_count, review_count

// S01 | M4 | golden/S01.json | Neo4j 5.26, read-only movie sample
MATCH (m:Entity)
WHERE m.entity_id = $entity_id OR ($entity_id IS NULL AND m.tconst = $tconst)
OPTIONAL MATCH (m)<-[:BELONGS_TO]-(:Product)<-[r:REVIEWED]-()
WITH m, count(r) AS review_count, avg(r.rating) AS score
RETURN m.entity_id AS entity_id, m.display_title AS display_title, m.year AS year,
       m.runtime_minutes AS runtime_minutes, m.imdb_title_type AS imdb_title_type,
       COLLECT {
         MATCH (m)-[:HAS_GENRE {source: 'imdb'}]->(g:Genre)
         RETURN g.name_zh ORDER BY g.genre_id
       } AS genres,
       COLLECT {
         MATCH (m)<-[:DIRECTED]-(d:Person)
         RETURN d.name ORDER BY d.person_id
       } AS directors,
       COLLECT {
         MATCH (m)<-[a:ACTED_IN]-(p:Person)
         RETURN p.name ORDER BY a.ordering IS NULL, coalesce(toInteger(a.ordering), 0), p.person_id
       } AS cast,
       review_count, round(score, 3, 'HALF_UP') AS avg_rating

// B10 | M4 | golden/B10.json | Neo4j 5.26, read-only movie sample
MATCH (a:Person)-[x:DIRECTED]->(m:Entity)<-[y:ACTED_IN]-(b:Person)
WHERE a.person_id <> b.person_id
  AND (NOT $strict OR all(c IN [x,y] WHERE c.sources IN ['imdb', 'imdb,page']))
WITH a, b, count(DISTINCT m) AS collaboration_count
WHERE collaboration_count >= $min_collaborations
ORDER BY collaboration_count DESC, a.person_id, b.person_id LIMIT $top_n
RETURN a.person_id AS director_id, a.name AS director_name,
       b.person_id AS actor_id, b.name AS actor_name, collaboration_count

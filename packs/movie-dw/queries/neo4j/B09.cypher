// B09 | M4 | golden/B09.json | Neo4j 5.26, read-only movie sample
MATCH (a:Person)-[x:ACTED_IN]->(m:Entity)<-[y:ACTED_IN]-(b:Person)
WHERE a.person_id < b.person_id
  AND (NOT $strict OR all(c IN [x,y] WHERE c.sources IN ['imdb', 'imdb,page']))
  AND ($genre_id IS NULL OR EXISTS {
    MATCH (m)-[link:HAS_GENRE]->(:Genre {genre_id: $genre_id})
    WHERE NOT $strict OR link.source = 'imdb'
  })
WITH a, b, count(DISTINCT m) AS collaboration_count
WHERE collaboration_count >= $min_collaborations
ORDER BY collaboration_count DESC, a.person_id, b.person_id LIMIT $top_n
RETURN a.person_id AS person1_id, a.name AS person1_name,
       b.person_id AS person2_id, b.name AS person2_name, collaboration_count

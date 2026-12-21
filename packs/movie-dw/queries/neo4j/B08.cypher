// B08 | M4 | golden/B08.json | Neo4j 5.26, read-only movie sample
MATCH (g:Genre)<-[link:HAS_GENRE]-(movie:Entity)
WHERE ($genre_id IS NULL OR g.genre_id = $genre_id)
  AND (NOT $strict OR link.source = 'imdb')
RETURN g.genre_id AS genre_id, g.name_zh AS name_zh, count(DISTINCT movie) AS entity_count
ORDER BY entity_count DESC, genre_id

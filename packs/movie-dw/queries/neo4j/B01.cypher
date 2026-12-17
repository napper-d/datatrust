// B01 | M4 | golden/B01.json | Neo4j 5.26, read-only movie sample
MATCH (m:Entity)
WHERE m.year >= $year_from AND m.year <= $year_to
RETURN m.year AS year, count(DISTINCT m.entity_id) AS entity_count
ORDER BY year

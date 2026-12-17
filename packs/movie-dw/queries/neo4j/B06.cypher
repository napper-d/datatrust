// B06 | M4 | golden/B06.json | Neo4j 5.26, read-only movie sample
MATCH (p:Person)
WHERE p.person_id = $person_id OR ($person_id IS NULL AND
      (p.name = $person_name OR (p.name_key = toLower($person_name)
       AND NOT EXISTS { (:Person {name: $person_name}) })))
MATCH (p)-[credit:DIRECTED]->(m:Entity)
WHERE NOT $strict OR credit.sources IN ['imdb', 'imdb,page']
RETURN p.person_id AS person_id, p.name AS name, count(DISTINCT m) AS directed_count
ORDER BY directed_count DESC, person_id

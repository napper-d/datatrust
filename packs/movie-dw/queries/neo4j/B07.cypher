// B07 | M4 | golden/B07.json | Neo4j 5.26, read-only movie sample
MATCH (p:Person)
WHERE p.person_id = $person_id OR ($person_id IS NULL AND
      (p.name = $person_name OR (p.name_key = toLower($person_name)
       AND NOT EXISTS { (:Person {name: $person_name}) })))
MATCH (p)-[credit:ACTED_IN]->(m:Entity)
WHERE NOT $strict OR credit.sources IN ['imdb', 'imdb,page']
RETURN p.person_id AS person_id, p.name AS name, count(DISTINCT m) AS acted_count,
       count(DISTINCT CASE WHEN credit.ordering =~ '[0-9]+' AND toInteger(credit.ordering) <= 5
                           THEN m END) AS lead_count
ORDER BY acted_count DESC, person_id

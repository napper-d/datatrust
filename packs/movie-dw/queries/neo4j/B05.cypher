// B05 | M4 | golden/B05.json | Neo4j 5.26, read-only movie sample
MATCH (m:Entity)
WHERE m.title_key CONTAINS toLower($keyword)
RETURN m.entity_id AS entity_id, m.display_title AS display_title, m.year AS year,
       m.size AS version_count,
       COUNT { (m)<-[:BELONGS_TO]-(:Product) } AS product_count,
       COUNT { (m)<-[:BELONGS_TO]-(:Product)<-[:REVIEWED]-() } AS review_count
ORDER BY review_count DESC, product_count DESC, entity_id
LIMIT $limit

// B14 | M4 | golden/B14.json (variant golden/B14.series.json) | Neo4j 5.26, read-only movie sample
// 汇总契约：单行 9 个标量列；first_* 取年份未知排最后、按年份/标题/entity_id 升序的首部影片。
MATCH (e:Entity)
WHERE e.display_title IS NOT NULL
  AND toLower(e.display_title) CONTAINS toLower($keyword)
OPTIONAL MATCH (e)<-[:BELONGS_TO]-(p:Product)
OPTIONAL MATCH (p)<-[r:REVIEWED]-()
WITH e, count(DISTINCT p) AS product_count, count(r) AS review_count
WITH collect({
  entity_id: e.entity_id,
  display_title: e.display_title,
  year: e.year,
  version_count: e.size,
  product_count: product_count,
  review_count: review_count
}) AS films
WITH size(films) AS entity_count,
     reduce(s = 0, f IN films | s + f.product_count) AS product_count,
     reduce(s = 0, f IN films | s + f.review_count) AS review_count,
     films
UNWIND (CASE WHEN size(films) = 0 THEN [null] ELSE films END) AS f
WITH entity_count, product_count, review_count, f
ORDER BY f.year IS NULL, f.year, f.display_title, f.entity_id
WITH entity_count, product_count, review_count, head(collect(f)) AS first
RETURN entity_count, product_count, review_count,
       first.entity_id AS first_entity_id,
       first.display_title AS first_title,
       first.year AS first_year,
       first.version_count AS first_version_count,
       first.product_count AS first_product_count,
       first.review_count AS first_review_count

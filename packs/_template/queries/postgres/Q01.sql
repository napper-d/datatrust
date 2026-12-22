-- 示例查询：替换为真实 SQL。
-- SQL 参数用 :name（可选参数缺失时自动补 NULL）；Cypher 参数用 $name。
SELECT id, name
FROM demo
ORDER BY id
LIMIT :limit

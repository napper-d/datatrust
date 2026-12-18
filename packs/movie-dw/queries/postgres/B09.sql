-- B09 | M2 | golden/B09.json
-- 按全部类型统计。entity_person 主键保证同一演员在同一影片只有一条 actor 边。
-- 先用固定 ID 顺序排除自身和反向组合，再对入榜的演员对查询姓名。
-- 任意两人合作次数不超过其中任一人的参演数，先排除不可能达到门槛的演员。
WITH appearances AS (
    SELECT entity_id, person_id COLLATE "C" AS id,
           count(*) OVER (PARTITION BY person_id) AS film_count
    FROM public.entity_person
    WHERE role = 'actor'
      AND (NOT :strict OR sources IN ('imdb', 'imdb,page'))
), actors AS (
    SELECT entity_id, id FROM appearances WHERE film_count >= :min_collaborations
), ranked AS (
    SELECT a.id AS person1_id, b.id AS person2_id, count(*) AS collaboration_count
    FROM actors a
    JOIN actors b ON a.entity_id = b.entity_id AND a.id < b.id
    GROUP BY a.id, b.id
    HAVING count(*) >= :min_collaborations
    ORDER BY collaboration_count DESC, a.id, b.id
    LIMIT :top_n
)
SELECT r.person1_id, p.name AS person1_name, r.person2_id, q.name AS person2_name,
       r.collaboration_count
FROM ranked r
JOIN public.person p ON p.person_id = r.person1_id
JOIN public.person q ON q.person_id = r.person2_id
ORDER BY r.collaboration_count DESC, r.person1_id, r.person2_id;

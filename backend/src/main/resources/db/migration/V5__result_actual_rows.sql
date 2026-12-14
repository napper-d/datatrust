-- 结果行本身也是证据。
-- 跨引擎差异视图需要把 golden 与各引擎的实际行并排展示，而 diff 只记录差异，
-- 无法还原未差异行；因此把对齐后的实际行单独存一列。
ALTER TABLE test_result ADD COLUMN actual JSONB;

COMMENT ON COLUMN test_result.actual IS
    '按契约 output 列顺序对齐后的实际行；NULL 表示没有可比较的结果（ERROR / SKIPPED）';

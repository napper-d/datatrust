-- 记录每条结果的证据来源，用于区分“现场执行”与“回放”。
-- LIVE      ：运行期真实连接引擎并执行
-- RECORDED  ：回放真实引擎执行后录下的 fixture
-- SYNTHETIC ：从 golden 复制生成的 fixture，仅用于开发/单测，不能作为验收证据

ALTER TABLE test_result ADD COLUMN evidence_source TEXT NOT NULL DEFAULT 'LIVE';

ALTER TABLE test_result ADD CONSTRAINT test_result_evidence_source_check
    CHECK (evidence_source IN ('LIVE', 'RECORDED', 'SYNTHETIC'));

COMMENT ON COLUMN test_result.evidence_source IS
    'LIVE=现场执行；RECORDED=真实结果回放；SYNTHETIC=golden 副本，不可作为验收证据';

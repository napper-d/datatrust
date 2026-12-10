-- DataTrust acceptance model (v0.2)
-- 目标：把“监控看板”时代的元数据扩展为“验收证据链”模型。
-- 原则：只增不改；旧字段保留，新字段提供默认值。

-- ---------------------------------------------------------------------------
-- 1. 运行：绑定契约版本与被测 ETL 构建
-- ---------------------------------------------------------------------------

ALTER TABLE test_run ADD COLUMN contract_version TEXT;
ALTER TABLE test_run ADD COLUMN sut_build        TEXT;
ALTER TABLE test_run ADD COLUMN sut_commit       TEXT;
ALTER TABLE test_run ADD COLUMN total_cases      INTEGER NOT NULL DEFAULT 0;
ALTER TABLE test_run ADD COLUMN completed_cases  INTEGER NOT NULL DEFAULT 0;

-- 同一套件 + 契约版本 + 构建号 + 触发方式，避免重复运行难以区分。
CREATE INDEX idx_test_run_contract ON test_run (contract_version, sut_build);

-- ---------------------------------------------------------------------------
-- 2. 结果：证据分层 + golden 版本
-- ---------------------------------------------------------------------------

ALTER TABLE test_result ADD COLUMN layer          TEXT    NOT NULL DEFAULT 'CONFORMANCE'
    CHECK (layer IN ('CONFORMANCE', 'RELIABILITY'));
ALTER TABLE test_result ADD COLUMN golden_version TEXT;
ALTER TABLE test_result ADD COLUMN truncated      BOOLEAN NOT NULL DEFAULT FALSE;

-- 一个运行里，同一用例 + 同一引擎只应有一条结果；用于编排层幂等。
CREATE UNIQUE INDEX uq_test_result_run_case_engine
    ON test_result (run_id, query_case_id, engine_profile_id);

-- ---------------------------------------------------------------------------
-- 3. 问题：绑定用例/引擎/契约版本，支持首次与最近出现
-- ---------------------------------------------------------------------------

ALTER TABLE issue DROP CONSTRAINT issue_status_check;
ALTER TABLE issue ADD CONSTRAINT issue_status_check
    CHECK (status IN ('OPEN', 'TRIAGED', 'FIXING', 'VERIFIED', 'CLOSED', 'ACCEPTED', 'WONTFIX'));

ALTER TABLE issue ADD COLUMN case_id          TEXT;
ALTER TABLE issue ADD COLUMN engine           TEXT;
ALTER TABLE issue ADD COLUMN contract_version TEXT;
ALTER TABLE issue ADD COLUMN first_seen_run   BIGINT REFERENCES test_run (id) ON DELETE SET NULL;
ALTER TABLE issue ADD COLUMN last_seen_run    BIGINT REFERENCES test_run (id) ON DELETE SET NULL;
ALTER TABLE issue ADD COLUMN dedup_key        TEXT;

-- 去重键：suite + case + engine + contractVersion。
CREATE UNIQUE INDEX uq_issue_dedup ON issue (dedup_key) WHERE dedup_key IS NOT NULL;
CREATE INDEX idx_issue_case_engine ON issue (case_id, engine);

-- ---------------------------------------------------------------------------
-- 4. 断言结果：24 项规则的逐条证据
-- ---------------------------------------------------------------------------

CREATE TABLE assertion_result (
    id           BIGSERIAL PRIMARY KEY,
    run_id       BIGINT      NOT NULL REFERENCES test_run (id) ON DELETE CASCADE,
    rule_id      TEXT        NOT NULL,
    rule_type    TEXT        NOT NULL,
    target       TEXT        NOT NULL,
    severity     TEXT        NOT NULL DEFAULT 'MEDIUM',
    status       TEXT        NOT NULL DEFAULT 'PENDING'
                 CHECK (status IN ('PENDING', 'PASS', 'FAIL', 'ERROR', 'SKIPPED')),
    actual_value JSONB       NOT NULL DEFAULT '{}'::jsonb,
    evidence     JSONB       NOT NULL DEFAULT '{}'::jsonb,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_assertion_result_run ON assertion_result (run_id);
CREATE INDEX idx_assertion_result_rule ON assertion_result (rule_id, status);

-- ---------------------------------------------------------------------------
-- 5. 问题流转：每次状态变化留痕
-- ---------------------------------------------------------------------------

CREATE TABLE issue_event (
    id          BIGSERIAL PRIMARY KEY,
    issue_id    BIGINT      NOT NULL REFERENCES issue (id) ON DELETE CASCADE,
    from_status TEXT,
    to_status   TEXT        NOT NULL,
    actor       TEXT,
    note        TEXT,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_issue_event_issue ON issue_event (issue_id, created_at);

-- ---------------------------------------------------------------------------
-- 6. 报告：按运行 + 格式保存，便于 API 直接返回
-- ---------------------------------------------------------------------------

CREATE TABLE report (
    id         BIGSERIAL PRIMARY KEY,
    run_id     BIGINT      NOT NULL REFERENCES test_run (id) ON DELETE CASCADE,
    format     TEXT        NOT NULL,
    content    TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (run_id, format)
);

-- ---------------------------------------------------------------------------
-- 7. Gate：补充评分与可读标签
-- ---------------------------------------------------------------------------

ALTER TABLE gate_result ADD COLUMN score INTEGER NOT NULL DEFAULT 0;
ALTER TABLE gate_result ADD COLUMN label TEXT;

-- DataTrust metadata baseline (v0.1)
-- 目标：先固定运行证据链的最小表集合，字段可在后续迁移中扩展。
-- 约定：所有时间使用 timestamptz；半结构化数据使用 jsonb；结果 append-only。

CREATE TABLE engine_profile (
    id          BIGSERIAL PRIMARY KEY,
    name        TEXT        NOT NULL UNIQUE,
    type        TEXT        NOT NULL,
    language    TEXT        NOT NULL,
    config      JSONB       NOT NULL DEFAULT '{}'::jsonb,
    enabled     BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE dataset (
    id          BIGSERIAL PRIMARY KEY,
    name        TEXT        NOT NULL UNIQUE,
    version     TEXT        NOT NULL,
    manifest    JSONB       NOT NULL DEFAULT '{}'::jsonb,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE test_suite (
    id          BIGSERIAL PRIMARY KEY,
    dataset_id  BIGINT      NOT NULL REFERENCES dataset (id),
    name        TEXT        NOT NULL,
    version     TEXT        NOT NULL,
    definition  JSONB       NOT NULL DEFAULT '{}'::jsonb,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (dataset_id, name, version)
);

CREATE TABLE query_case (
    id          BIGSERIAL PRIMARY KEY,
    suite_id    BIGINT      NOT NULL REFERENCES test_suite (id) ON DELETE CASCADE,
    query_id    TEXT        NOT NULL,
    title       TEXT,
    tier        TEXT        NOT NULL DEFAULT 'core',
    severity    TEXT        NOT NULL DEFAULT 'HIGH',
    definition  JSONB       NOT NULL DEFAULT '{}'::jsonb,
    UNIQUE (suite_id, query_id)
);

CREATE TABLE test_run (
    id            BIGSERIAL PRIMARY KEY,
    suite_id      BIGINT      NOT NULL REFERENCES test_suite (id),
    status        TEXT        NOT NULL DEFAULT 'PENDING'
                  CHECK (status IN ('PENDING', 'RUNNING', 'SUCCESS', 'FAILED', 'CANCELLED')),
    triggered_by  TEXT        NOT NULL DEFAULT 'manual',
    started_at    TIMESTAMPTZ,
    finished_at   TIMESTAMPTZ,
    summary       JSONB       NOT NULL DEFAULT '{}'::jsonb,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_test_run_status ON test_run (status);
CREATE INDEX idx_test_run_suite ON test_run (suite_id, created_at DESC);

CREATE TABLE test_result (
    id                 BIGSERIAL PRIMARY KEY,
    run_id             BIGINT      NOT NULL REFERENCES test_run (id) ON DELETE CASCADE,
    query_case_id      BIGINT      NOT NULL REFERENCES query_case (id),
    engine_profile_id  BIGINT      NOT NULL REFERENCES engine_profile (id),
    status             TEXT        NOT NULL DEFAULT 'PENDING'
                       CHECK (status IN ('PENDING', 'RUNNING', 'PASS', 'FAIL', 'ERROR', 'SKIPPED')),
    row_count          INTEGER,
    elapsed_ms         BIGINT,
    result_hash        TEXT,
    diff               JSONB,
    error_message      TEXT,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_test_result_run ON test_result (run_id);
CREATE INDEX idx_test_result_case ON test_result (query_case_id);

CREATE TABLE issue (
    id          BIGSERIAL PRIMARY KEY,
    run_id      BIGINT      REFERENCES test_run (id) ON DELETE SET NULL,
    result_id   BIGINT      REFERENCES test_result (id) ON DELETE SET NULL,
    severity    TEXT        NOT NULL DEFAULT 'MEDIUM',
    status      TEXT        NOT NULL DEFAULT 'OPEN'
                CHECK (status IN ('OPEN', 'TRIAGED', 'FIXING', 'VERIFYING', 'CLOSED', 'WONTFIX')),
    title       TEXT        NOT NULL,
    detail      JSONB       NOT NULL DEFAULT '{}'::jsonb,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_issue_status ON issue (status, severity);

CREATE TABLE gate_result (
    id          BIGSERIAL PRIMARY KEY,
    run_id      BIGINT      NOT NULL REFERENCES test_run (id) ON DELETE CASCADE,
    decision    TEXT        NOT NULL CHECK (decision IN ('PASS', 'WARN', 'BLOCK')),
    policy      JSONB       NOT NULL DEFAULT '{}'::jsonb,
    reasons     JSONB       NOT NULL DEFAULT '[]'::jsonb,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE lineage_node (
    id          BIGSERIAL PRIMARY KEY,
    kind        TEXT        NOT NULL,
    name        TEXT        NOT NULL,
    metadata    JSONB       NOT NULL DEFAULT '{}'::jsonb,
    UNIQUE (kind, name)
);

CREATE TABLE lineage_edge (
    id          BIGSERIAL PRIMARY KEY,
    from_id     BIGINT      NOT NULL REFERENCES lineage_node (id) ON DELETE CASCADE,
    to_id       BIGINT      NOT NULL REFERENCES lineage_node (id) ON DELETE CASCADE,
    kind        TEXT        NOT NULL,
    metadata    JSONB       NOT NULL DEFAULT '{}'::jsonb,
    UNIQUE (from_id, to_id, kind)
);

CREATE TABLE observation (
    id          BIGSERIAL PRIMARY KEY,
    run_id      BIGINT      REFERENCES test_run (id) ON DELETE SET NULL,
    source      TEXT        NOT NULL,
    metrics     JSONB       NOT NULL DEFAULT '{}'::jsonb,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

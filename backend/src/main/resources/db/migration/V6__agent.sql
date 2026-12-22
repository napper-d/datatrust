-- Local exploratory tasks are deliberately outside the acceptance suite / Gate.
CREATE TABLE agent_plan (
    id UUID PRIMARY KEY,
    parent_id UUID REFERENCES agent_plan(id),
    prompt TEXT NOT NULL,
    snapshot JSONB NOT NULL,
    saved_name TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE agent_run (
    id UUID PRIMARY KEY,
    plan_id UUID NOT NULL REFERENCES agent_plan(id),
    status TEXT NOT NULL CHECK (status IN ('QUEUED','RUNNING','DONE','CANCELLED','FAILED')),
    report JSONB NOT NULL DEFAULT '{}',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX agent_run_plan ON agent_run(plan_id,created_at DESC);

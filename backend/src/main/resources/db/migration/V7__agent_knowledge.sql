-- Local, user-confirmed examples. The run and the referenced plan remain immutable.
CREATE TABLE agent_knowledge (
    id UUID PRIMARY KEY,
    run_id UUID NOT NULL UNIQUE REFERENCES agent_run(id),
    note TEXT NOT NULL CHECK (length(note) BETWEEN 1 AND 300),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    revoked_at TIMESTAMPTZ
);
CREATE INDEX agent_knowledge_active ON agent_knowledge(created_at DESC) WHERE revoked_at IS NULL;
ALTER TABLE agent_run ADD COLUMN adaptive BOOLEAN NOT NULL DEFAULT FALSE;

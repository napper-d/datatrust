-- NULL preserves the full acceptance workflow for all existing runs.
ALTER TABLE test_run ADD COLUMN focused_case varchar(128),
                     ADD COLUMN focused_definition text,
                     ADD CONSTRAINT run_focus_complete CHECK (
                         (focused_case IS NULL) = (focused_definition IS NULL)
                     );

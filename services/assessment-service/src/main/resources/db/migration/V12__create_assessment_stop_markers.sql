CREATE TABLE assessment_stop_markers (
    assessment_id UUID PRIMARY KEY REFERENCES assessments(id) ON DELETE CASCADE,
    stopping_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    stopped_by UUID NULL REFERENCES users(id) ON DELETE SET NULL
);

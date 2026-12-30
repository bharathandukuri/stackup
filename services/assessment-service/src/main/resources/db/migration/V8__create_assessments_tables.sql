CREATE TABLE assessments (
    id UUID PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    description TEXT NULL,
    instructions_markdown TEXT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    duration_minutes INT NOT NULL,
    starts_at TIMESTAMPTZ NULL,
    ends_at TIMESTAMPTZ NULL,
    published_at TIMESTAMPTZ NULL,
    archived_at TIMESTAMPTZ NULL,
    lock_version BIGINT NOT NULL DEFAULT 0,
    created_by UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_assessments_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    CONSTRAINT chk_assessments_duration CHECK (duration_minutes > 0),
    CONSTRAINT chk_assessments_window CHECK (starts_at IS NULL OR ends_at IS NULL OR starts_at < ends_at)
);

CREATE INDEX idx_assessments_status_window
    ON assessments (status, starts_at, ends_at);

CREATE INDEX idx_assessments_created_at
    ON assessments (created_at DESC);

CREATE TABLE assessment_questions (
    id UUID PRIMARY KEY,
    assessment_id UUID NOT NULL REFERENCES assessments(id) ON DELETE CASCADE,
    mcq_id UUID NOT NULL REFERENCES mcqs(id) ON DELETE RESTRICT,
    question_order INT NOT NULL,
    marks NUMERIC(8, 2) NOT NULL DEFAULT 1.00,
    negative_marks NUMERIC(8, 2) NOT NULL DEFAULT 0.00,
    CONSTRAINT uq_assessment_questions_order UNIQUE (assessment_id, question_order),
    CONSTRAINT uq_assessment_questions_mcq UNIQUE (assessment_id, mcq_id),
    CONSTRAINT chk_assessment_questions_order CHECK (question_order >= 0),
    CONSTRAINT chk_assessment_questions_marks CHECK (marks > 0),
    CONSTRAINT chk_assessment_questions_negative_marks CHECK (negative_marks >= 0)
);

CREATE INDEX idx_assessment_questions_assessment_order
    ON assessment_questions (assessment_id, question_order);

CREATE INDEX idx_assessment_questions_mcq_id
    ON assessment_questions (mcq_id);

CREATE TABLE assessment_question_snapshots (
    id UUID PRIMARY KEY,
    assessment_id UUID NOT NULL REFERENCES assessments(id) ON DELETE CASCADE,
    source_mcq_id UUID NOT NULL REFERENCES mcqs(id) ON DELETE RESTRICT,
    question_order INT NOT NULL,
    marks NUMERIC(8, 2) NOT NULL DEFAULT 1.00,
    negative_marks NUMERIC(8, 2) NOT NULL DEFAULT 0.00,
    prompt_markdown TEXT NOT NULL,
    explanation_markdown TEXT NULL,
    difficulty VARCHAR(20) NOT NULL,
    selection_mode VARCHAR(20) NOT NULL,
    CONSTRAINT uq_assessment_q_snapshots_order UNIQUE (assessment_id, question_order),
    CONSTRAINT uq_assessment_q_snapshots_source UNIQUE (assessment_id, source_mcq_id),
    CONSTRAINT chk_assessment_q_snapshots_order CHECK (question_order >= 0),
    CONSTRAINT chk_assessment_q_snapshots_marks CHECK (marks > 0),
    CONSTRAINT chk_assessment_q_snapshots_negative_marks CHECK (negative_marks >= 0),
    CONSTRAINT chk_assessment_q_snapshots_difficulty CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    CONSTRAINT chk_assessment_q_snapshots_selection_mode CHECK (selection_mode IN ('SINGLE', 'MULTI'))
);

CREATE INDEX idx_assessment_q_snapshots_assessment_order
    ON assessment_question_snapshots (assessment_id, question_order);

CREATE INDEX idx_assessment_q_snapshots_source_mcq_id
    ON assessment_question_snapshots (source_mcq_id);

CREATE TABLE assessment_option_snapshots (
    id UUID PRIMARY KEY,
    question_snapshot_id UUID NOT NULL REFERENCES assessment_question_snapshots(id) ON DELETE CASCADE,
    source_option_id UUID NULL,
    option_order INT NOT NULL,
    label_markdown TEXT NOT NULL,
    is_correct BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT uq_assessment_opt_snapshots_order UNIQUE (question_snapshot_id, option_order),
    CONSTRAINT chk_assessment_opt_snapshots_order CHECK (option_order >= 0)
);

CREATE INDEX idx_assessment_opt_snapshots_question_order
    ON assessment_option_snapshots (question_snapshot_id, option_order);

CREATE TABLE assessment_question_media_refs (
    question_snapshot_id UUID NOT NULL REFERENCES assessment_question_snapshots(id) ON DELETE CASCADE,
    file_id UUID NOT NULL REFERENCES stored_files(id) ON DELETE RESTRICT,
    PRIMARY KEY (question_snapshot_id, file_id)
);

CREATE INDEX idx_assessment_q_media_refs_file_id
    ON assessment_question_media_refs (file_id);

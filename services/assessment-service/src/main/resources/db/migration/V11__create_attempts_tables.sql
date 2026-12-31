ALTER TABLE assessments
    ADD COLUMN stopped_at TIMESTAMPTZ NULL,
    ADD COLUMN stopped_by UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    ADD CONSTRAINT chk_assessments_stopped_consistency CHECK (
        (stopped_at IS NULL AND stopped_by IS NULL)
        OR (stopped_at IS NOT NULL AND status IN ('PUBLISHED', 'ARCHIVED'))
    );

ALTER TABLE assessment_question_snapshots
    ADD CONSTRAINT uq_assessment_q_snapshots_id_assessment UNIQUE (id, assessment_id);

CREATE TABLE attempts (
    id UUID PRIMARY KEY,
    assessment_id UUID NOT NULL REFERENCES assessments(id) ON DELETE RESTRICT,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    candidate_email VARCHAR(320) NOT NULL,
    attempt_number INT NOT NULL DEFAULT 1,
    status VARCHAR(20) NOT NULL,
    started_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    deadline_at TIMESTAMPTZ NOT NULL,
    submitted_at TIMESTAMPTZ NULL,
    finalized_at TIMESTAMPTZ NULL,
    active_session_id UUID NULL,
    session_epoch BIGINT NOT NULL DEFAULT 1,
    score NUMERIC(10, 2) NULL,
    max_score NUMERIC(10, 2) NULL,
    terminated_at TIMESTAMPTZ NULL,
    terminated_by UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    termination_reason TEXT NULL,
    reset_at TIMESTAMPTZ NULL,
    reset_by UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_attempts_id_assessment UNIQUE (id, assessment_id),
    CONSTRAINT uq_attempts_user_number UNIQUE (assessment_id, user_id, attempt_number),
    CONSTRAINT chk_attempts_status
        CHECK (status IN ('IN_PROGRESS', 'SUBMITTED', 'EXPIRED', 'STOPPED', 'TERMINATED', 'RESET')),
    CONSTRAINT chk_attempts_positive_bounds
        CHECK (attempt_number > 0 AND session_epoch >= 1 AND deadline_at >= started_at),
    CONSTRAINT chk_attempts_scores
        CHECK ((score IS NULL OR score >= 0) AND (max_score IS NULL OR max_score >= 0)),
    CONSTRAINT chk_attempts_session_consistency CHECK (
        (status = 'IN_PROGRESS' AND active_session_id IS NOT NULL)
        OR (status <> 'IN_PROGRESS' AND active_session_id IS NULL)
    ),
    CONSTRAINT chk_attempts_finalized_consistency CHECK (
        (status = 'IN_PROGRESS' AND finalized_at IS NULL)
        OR (status <> 'IN_PROGRESS' AND finalized_at IS NOT NULL)
    ),
    CONSTRAINT chk_attempts_submitted_consistency CHECK (
        (status = 'SUBMITTED' AND submitted_at IS NOT NULL)
        OR (status = 'RESET')
        OR (status NOT IN ('SUBMITTED', 'RESET') AND submitted_at IS NULL)
    ),
    CONSTRAINT chk_attempts_terminated_consistency CHECK (
        (status = 'TERMINATED' AND terminated_at IS NOT NULL AND termination_reason IS NOT NULL AND LENGTH(TRIM(termination_reason)) > 0)
        OR (status = 'RESET' AND ((terminated_at IS NULL AND terminated_by IS NULL AND termination_reason IS NULL) OR (terminated_at IS NOT NULL AND termination_reason IS NOT NULL AND LENGTH(TRIM(termination_reason)) > 0)))
        OR (status NOT IN ('TERMINATED', 'RESET') AND terminated_at IS NULL AND terminated_by IS NULL AND termination_reason IS NULL)
    ),
    CONSTRAINT chk_attempts_reset_consistency CHECK (
        (status = 'RESET' AND reset_at IS NOT NULL)
        OR (status <> 'RESET' AND reset_at IS NULL AND reset_by IS NULL)
    )
);

CREATE UNIQUE INDEX uq_attempts_active_per_user
    ON attempts (assessment_id, user_id)
    WHERE status <> 'RESET';

CREATE INDEX idx_attempts_in_progress_deadline
    ON attempts (deadline_at ASC)
    WHERE status = 'IN_PROGRESS';

CREATE INDEX idx_attempts_assessment_email
    ON attempts (assessment_id, LOWER(candidate_email))
    WHERE status <> 'RESET';

CREATE TABLE attempt_answers (
    id UUID PRIMARY KEY,
    attempt_id UUID NOT NULL,
    assessment_id UUID NOT NULL,
    question_snapshot_id UUID NOT NULL,
    question_type VARCHAR(30) NOT NULL DEFAULT 'MCQ',
    answer_payload JSONB NOT NULL,
    session_epoch BIGINT NOT NULL,
    client_seq BIGINT NOT NULL,
    grading_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    marks_awarded NUMERIC(8, 2) NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_attempt_answers_question UNIQUE (attempt_id, question_snapshot_id),
    CONSTRAINT fk_attempt_answers_attempt_assessment
        FOREIGN KEY (attempt_id, assessment_id) REFERENCES attempts(id, assessment_id) ON DELETE CASCADE,
    CONSTRAINT fk_attempt_answers_question_assessment
        FOREIGN KEY (question_snapshot_id, assessment_id) REFERENCES assessment_question_snapshots(id, assessment_id) ON DELETE RESTRICT,
    CONSTRAINT chk_attempt_answers_question_type
        CHECK (question_type IN ('MCQ')),
    CONSTRAINT chk_attempt_answers_client_seq
        CHECK (client_seq >= 0 AND session_epoch >= 1),
    CONSTRAINT chk_attempt_answers_grading_status
        CHECK (grading_status IN ('PENDING', 'GRADED', 'UNGRADED')),
    CONSTRAINT chk_attempt_answers_marks_consistency CHECK (
        (grading_status = 'GRADED' AND marks_awarded IS NOT NULL)
        OR (grading_status IN ('PENDING', 'UNGRADED') AND marks_awarded IS NULL)
    )
);

CREATE INDEX idx_attempt_answers_attempt
    ON attempt_answers (attempt_id);

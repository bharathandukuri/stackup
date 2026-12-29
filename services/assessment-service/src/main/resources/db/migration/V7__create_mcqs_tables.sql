CREATE TABLE mcqs (
    id UUID PRIMARY KEY,
    topic_id UUID NOT NULL REFERENCES topics(id) ON DELETE RESTRICT,
    prompt_markdown TEXT NOT NULL,
    explanation_markdown TEXT NULL,
    difficulty VARCHAR(20) NOT NULL DEFAULT 'MEDIUM',
    selection_mode VARCHAR(20) NOT NULL DEFAULT 'SINGLE',
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    lock_version BIGINT NOT NULL DEFAULT 0,
    created_by UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_mcqs_difficulty CHECK (difficulty IN ('EASY', 'MEDIUM', 'HARD')),
    CONSTRAINT chk_mcqs_selection_mode CHECK (selection_mode IN ('SINGLE', 'MULTI')),
    CONSTRAINT chk_mcqs_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED'))
);

CREATE INDEX idx_mcqs_topic_status_created
    ON mcqs (topic_id, status, created_at DESC);

CREATE INDEX idx_mcqs_status_difficulty_created
    ON mcqs (status, difficulty, created_at DESC);

CREATE TABLE mcq_options (
    id UUID PRIMARY KEY,
    mcq_id UUID NOT NULL REFERENCES mcqs(id) ON DELETE CASCADE,
    option_order INT NOT NULL,
    label_markdown TEXT NOT NULL,
    is_correct BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT uq_mcq_options_order UNIQUE (mcq_id, option_order),
    CONSTRAINT chk_mcq_options_order_non_negative CHECK (option_order >= 0)
);

CREATE INDEX idx_mcq_options_mcq_id
    ON mcq_options (mcq_id, option_order);

CREATE TABLE mcq_media_refs (
    mcq_id UUID NOT NULL REFERENCES mcqs(id) ON DELETE CASCADE,
    file_id UUID NOT NULL REFERENCES stored_files(id) ON DELETE RESTRICT,
    PRIMARY KEY (mcq_id, file_id)
);

CREATE INDEX idx_mcq_media_refs_file_id
    ON mcq_media_refs (file_id);

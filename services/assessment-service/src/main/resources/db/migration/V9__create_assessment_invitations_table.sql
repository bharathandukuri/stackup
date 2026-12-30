CREATE TABLE assessment_invitations (
    id UUID PRIMARY KEY,
    assessment_id UUID NOT NULL REFERENCES assessments(id) ON DELETE CASCADE,
    email VARCHAR(320) NOT NULL,
    invited_by UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    invited_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    delivery_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    last_delivery_error TEXT NULL,
    last_sent_at TIMESTAMPTZ NULL,
    revoked_at TIMESTAMPTZ NULL,
    revoked_by UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_assessment_invitations_delivery_status
        CHECK (delivery_status IN ('PENDING', 'SENT', 'FAILED'))
);

CREATE UNIQUE INDEX uq_assessment_invitations_assessment_email
    ON assessment_invitations (assessment_id, LOWER(email));

CREATE INDEX idx_assessment_invitations_assessment_invited
    ON assessment_invitations (assessment_id, invited_at DESC);

CREATE INDEX idx_assessment_invitations_email_active
    ON assessment_invitations (LOWER(email))
    WHERE revoked_at IS NULL;

CREATE TABLE invitation_email_outbox (
    id UUID PRIMARY KEY,
    invitation_id UUID NOT NULL REFERENCES assessment_invitations(id) ON DELETE CASCADE,
    assessment_id UUID NOT NULL REFERENCES assessments(id) ON DELETE CASCADE,
    recipient_email VARCHAR(320) NOT NULL,
    assessment_published_at TIMESTAMPTZ NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempt_count INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 5,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    locked_by VARCHAR(120) NULL,
    locked_at TIMESTAMPTZ NULL,
    lease_until TIMESTAMPTZ NULL,
    sent_at TIMESTAMPTZ NULL,
    last_error TEXT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_invitation_email_outbox_status
        CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'FAILED', 'SKIPPED')),
    CONSTRAINT chk_invitation_email_outbox_attempts
        CHECK (attempt_count >= 0 AND max_attempts > 0)
);

CREATE INDEX idx_invitation_email_outbox_pending
    ON invitation_email_outbox (next_attempt_at ASC, created_at ASC)
    WHERE status = 'PENDING';

CREATE INDEX idx_invitation_email_outbox_processing_lease
    ON invitation_email_outbox (lease_until ASC)
    WHERE status = 'PROCESSING';

CREATE INDEX idx_invitation_email_outbox_invitation
    ON invitation_email_outbox (invitation_id, created_at DESC);

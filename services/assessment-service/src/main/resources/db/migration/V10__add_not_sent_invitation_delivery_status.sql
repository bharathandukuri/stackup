ALTER TABLE assessment_invitations
    DROP CONSTRAINT chk_assessment_invitations_delivery_status,
    ADD CONSTRAINT chk_assessment_invitations_delivery_status
        CHECK (delivery_status IN ('PENDING', 'SENT', 'FAILED', 'NOT_SENT'));

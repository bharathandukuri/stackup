ALTER TABLE assessments
    ADD COLUMN result_release_policy VARCHAR(30) NOT NULL DEFAULT 'AFTER_WINDOW_ENDS',
    ADD COLUMN results_release_at TIMESTAMPTZ NULL,
    ADD COLUMN results_released_at TIMESTAMPTZ NULL,
    ADD CONSTRAINT chk_assessments_result_release_policy
        CHECK (result_release_policy IN ('AFTER_WINDOW_ENDS', 'IMMEDIATELY_ON_SUBMIT', 'SCHEDULED_AT')),
    ADD CONSTRAINT chk_assessments_results_release_at_consistency
        CHECK (
            (result_release_policy = 'SCHEDULED_AT' AND results_release_at IS NOT NULL)
            OR (result_release_policy <> 'SCHEDULED_AT' AND results_release_at IS NULL)
        ),
    ADD CONSTRAINT chk_assessments_results_release_after_end
        CHECK (results_release_at IS NULL OR ends_at IS NULL OR results_release_at >= ends_at),
    ADD CONSTRAINT chk_assessments_results_released_at_state
        CHECK (results_released_at IS NULL OR status IN ('PUBLISHED', 'ARCHIVED'));

package com.stackup.assessment_service.attempt.service;

import java.util.UUID;

/**
 * Port for querying attempt/stop state on an assessment or invited email without tight
 * coupling before full attempt tracking is introduced in Step 2.
 */
public interface InvitationAttemptLookup {

    boolean hasAttempt(UUID assessmentId, String email);

    boolean isStopped(UUID assessmentId);
}

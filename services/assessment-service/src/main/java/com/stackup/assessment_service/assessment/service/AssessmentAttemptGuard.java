package com.stackup.assessment_service.assessment.service;

import java.util.UUID;

public interface AssessmentAttemptGuard {

    boolean hasAttempts(UUID assessmentId);
}

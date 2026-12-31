package com.stackup.assessment_service.assessment.service;

import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class NoOpAssessmentAttemptGuard implements AssessmentAttemptGuard {

    @Override
    public boolean hasAttempts(UUID assessmentId) {
        return false;
    }
}

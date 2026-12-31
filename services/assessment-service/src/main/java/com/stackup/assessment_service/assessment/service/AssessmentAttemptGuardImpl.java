package com.stackup.assessment_service.assessment.service;

import com.stackup.assessment_service.attempt.repository.AttemptRepository;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class AssessmentAttemptGuardImpl implements AssessmentAttemptGuard {

    private final AttemptRepository attemptRepository;

    public AssessmentAttemptGuardImpl(AttemptRepository attemptRepository) {
        this.attemptRepository = attemptRepository;
    }

    @Override
    public boolean hasAttempts(UUID assessmentId) {
        return attemptRepository.existsByAssessmentId(assessmentId);
    }
}
